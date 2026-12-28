#!/usr/bin/env python3

# Licensed to the Apache Software Foundation (ASF) under one or more
# contributor license agreements. See the NOTICE file distributed with
# this work for additional information regarding copyright ownership.
# The ASF licenses this file to You under the Apache License, Version 2.0
# (the "License"); you may not use this file except in compliance with
# the License. You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

"""Require an explicit review handoff after Codex changes repository deliverables."""

from __future__ import annotations

from collections import defaultdict
import hashlib
from io import BytesIO
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from typing import Any

PATCH_FILE_PATTERN = re.compile(r"^\*\*\* (?:(?:Add|Delete|Update) File|Move to): (.+)$", re.MULTILINE)
FIELD_PATTERN = r"(?P<emphasis>\*\*)?{label}:(?(emphasis)(?:\*\*)?)[ \t]*(?P<value>.*?)"
FIELD_PREFIX_PATTERN = re.compile(r"^[ \t]*(?:[-*][ \t]+)?(?:#{1,6}[ \t]+)?")
FENCE_PATTERN = re.compile(r"(?:`{3,}[^`]*|~{3,}.*)")
FENCE_OPEN_PATTERN = re.compile(r"^ {0,3}(?P<fence>`{3,}|~{3,})(?P<info>.*)$")
SNAPSHOT_TOOL_NAMES = frozenset({"Bash", "apply_patch", "exec_command", "write_stdin"})
COMMIT_EXEMPT_SUFFIXES = frozenset({".adoc", ".md", ".rst"})
PASSING_RESULT = "Mergeable"
PAUSED_RESULTS = frozenset({"Not Mergeable", "Review Incomplete"})
PUBLIC_METHOD_JAVADOC = "public"
JAVA_NON_CODE = re.compile(
    r'"""(?:\\.|(?!""").)*"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|'
    r'(?P<doc>/\*\*(?!/).*?\*/|///[^\n]*)|//[^\n]*|/\*.*?\*/', re.DOTALL,
)
ANNOTATION = re.compile(r"@\s*(?!interface\b)[\w$.]+(?:\s*\()?")


def _without_annotations(code: str) -> str:
    parts = []
    start = 0
    for match in ANNOTATION.finditer(code):
        if match.start() < start:
            continue
        parts.append(code[start:match.start()])
        start = match.end()
        if match[0].endswith("("):
            depth = 1
            while depth and start < len(code) and code[start] != ";":
                depth += (code[start] == "(") - (code[start] == ")")
                start += 1
    parts.append(code[start:])
    return " ".join(parts)


def _restricted_javadocs(source: str, primary_type: str = "") -> dict[str, str]:
    """Keep declaration order and comment fingerprints, without retaining Java source."""
    if "/**" not in source and "///" not in source:
        return {}
    code = JAVA_NON_CODE.sub(lambda m: "\0" + hashlib.sha256(m["doc"].encode()).hexdigest() + " " if m["doc"] else " ", source)
    code = _without_annotations(code)
    if "\0" not in code:
        return {}
    code = re.sub(r"=\s*(?:new\s+[\w$.]+(?:\s*\[\])+\s*)?\{(?:[^{};]|\{[^{};]*\})*\}", "=0", code)
    owners = []
    constants = {}
    anonymous = 0
    result = {}
    for header, boundary in re.findall(r"([^{};]*)([{};]|$)", code):
        kind, type_name = owners[-1] if owners else ("", primary_type)
        owner = ".".join(name for index, (_, name) in enumerate(owners) if name and (index or name != primary_type))
        if owner and kind != "block":
            result.setdefault(owner + ".<type>", "")
        anonymous_class = boundary == "{" and re.search(r"\bnew\s+[^()]+\s*\(.*\)\s*$", header, re.DOTALL)
        if kind == "constants":
            # Enum arguments may contain commas. Only the first top-level semicolon ends the constant list.
            while re.search(r"\([^()]*\)", header):
                header = re.sub(r"\([^()]*\)", "", header)
            body = ""
            for constant in re.finditer(r"(?:^|,)\s*(?:\0([a-f0-9]+)\s*)*([\w$]+)\s*(?=[(,]|$)", header):
                result[(owner + "." if owner else "") + "enum:" + constant[2]] = constant[1] or ""
                constants[len(owners)] = constant[2]
                if constant.end() == len(header):
                    body = constant[2]
            if boundary == "{":
                if not body and anonymous_class:
                    anonymous += 1
                    body = "$" + str(anonymous)
                elif not body and header.rstrip().endswith(")"):
                    # An argument with its own brace pair split the constant from its class body.
                    body = constants.get(len(owners), "")
                owners.append(("class", body) if body else ("block", ""))
            elif boundary == ";":
                owners[-1] = ("enum", type_name)
            elif boundary == "}":
                owners.pop()
            continue
        if boundary == "{":
            nested = re.search(r"\b(class|interface|record|enum)\s+([\w$]+)", header)
            if nested:
                if kind == "block" and not type_name:
                    anonymous += 1
                    owners[-1] = ("block", "$" + str(anonymous))
                owners.append(("constants" if nested[1] == "enum" else nested[1], nested[2]))
                continue
            # A braced constructor argument can leave only the end of the argument list here.
            if anonymous_class or (header.rstrip().endswith(")") and header.count(")") > header.count("(")):
                assigned = re.search(r"([\w$]+)\s*=\s*new\b", header)
                if not assigned:
                    anonymous += 1
                owners.append(("class", "$" + (assigned[1] if assigned else str(anonymous))))
            else:
                owners.append(("block", ""))
        elif boundary == "}" and owners:
            owners.pop()
        if kind == "block":
            continue
        docs = re.findall(r"\0([a-f0-9]+)", header)
        declaration = re.sub(r"\0[a-f0-9]+", "", header).strip()
        private = bool(re.search(r"\bprivate\b", declaration))
        prefix, method, parameters = declaration.partition("=")[0].partition("(")
        prefix = re.sub(r"^(?:(?:public|protected|private|static|final|abstract|synchronized|native|strictfp|default)\b\s*)+", "", prefix)
        while prefix.startswith("<") and re.search(r"<[^<>]*>", prefix):
            prefix = re.sub(r"<[^<>]*>", "", prefix).lstrip()
        names = re.findall(r"[\w$]+", prefix)
        if not names or {"class", "interface", "record", "enum"}.intersection(names[:-1]):
            continue
        member = names[-1]
        if kind == "record" and names == [type_name] and not method and boundary == "{":
            member = "<init>(<compact>)"
        elif method:
            if ")" not in parameters:
                continue
            if names == [type_name] or (not kind and len(names) == 1):
                member = "<init>"
            elif not private and (kind == "interface" or re.search(r"\bpublic\b", declaration)):
                # A visibility change can retain the method's existing documentation.
                if docs:
                    docs = [PUBLIC_METHOD_JAVADOC + docs[-1]]
            elif not kind and not private and "protected" not in declaration and (boundary == ";" or re.search(r"\b(?:default|static)\b", declaration)):
                # A partial hunk may omit an interface declaration. Check the full file after the write.
                continue
            types = re.sub(r"\bfinal\b|\s+[\w$]+(?=\s*(?:,|$))", "", parameters.partition(")")[0])
            member += "(" + "".join(types.split()) + ")"
            if boundary == "{":
                owners[-1] = ("block", re.sub(r"\W+", "$", member))
        elif private and len(names) >= 2:
            fields = declaration[declaration.partition("=")[0].rfind(">") + 1:]
            first = re.findall(r"[\w$]+", re.split(r"[,=]", fields, maxsplit=1)[0])
            while re.search(r"\([^()]*\)", fields):
                fields = re.sub(r"\([^()]*\)", "", fields)
            others = re.findall(r",\s*([^\W\d][\w$]*|\$[\w$]*)\s*(?:\[\]\s*)*(?==|,|$)", fields)
            member = ",".join([first[-1] if first else member, *others])
        else:
            continue
        result[f"{owner}.{member}" if owner else member] = docs[-1] if docs else ""
    return result


def _javadoc_key(member: str, doc: str, retained_names: set[str]) -> tuple[str, str, str]:
    declaration, method, _ = member.partition("(")
    owner, _, name = declaration.rpartition(".")
    if method:
        kind = "constructor" if name == "<init>" else "method"
        if declaration in retained_names:
            kind += ":" + name
    else:
        kind = "constant" if name.startswith("enum:") else "field"
    return owner, kind, doc.removeprefix(PUBLIC_METHOD_JAVADOC)


def _only_owners_renamed(before: dict[str, str], after: dict[str, str]) -> bool:
    if len(before) != len(after):
        return False
    for (old, original), (new, current) in zip(before.items(), after.items()):
        if original != current or old != new and (old in after or new in before):
            return False
        if original and old != new:
            old_owner = old.partition("(")[0].rpartition(".")[0]
            new_owner = new.partition("(")[0].rpartition(".")[0]
            if not old_owner or not new_owner or old[len(old_owner):] != new[len(new_owner):]:
                return False
    return True


def _added_javadocs(before: dict[str, str], after: dict[str, str]) -> list[str]:
    retained_names = {key.partition("(")[0] for key in before if "(" in key} & {key.partition("(")[0] for key in after if "(" in key}
    previous = defaultdict(int)
    groups = []
    for key, fingerprint in before.items():
        if fingerprint and "," in key and "(" not in key:
            owner, _, names = key.rpartition(".")
            groups.append((owner, set(names.split(",")), fingerprint))
        elif fingerprint and key not in after:
            previous[_javadoc_key(key, fingerprint, retained_names)] += 1
    # An existing comment retained on a public method cannot also document a new helper.
    for key, fingerprint in after.items():
        if fingerprint.startswith(PUBLIC_METHOD_JAVADOC) and before.get(key) != fingerprint:
            previous[_javadoc_key(key, fingerprint, retained_names)] -= 1
    result = []
    for member, doc in after.items():
        if not doc or doc.startswith(PUBLIC_METHOD_JAVADOC) or before.get(member):
            continue
        owner, _, names = member.rpartition(".")
        if any(owner == scope and doc == original and fields.issuperset(names.split(",")) for scope, fields, original in groups):
            continue
        # Each renamed declaration can retain its existing documentation once.
        if member not in before and ("(" in member or "," not in member):
            identity = _javadoc_key(member, doc, retained_names)
            if previous[identity] > 0:
                previous[identity] -= 1
                continue
        result.append(member)
    return [] if result and _only_owners_renamed(before, after) else result


def _file_javadocs(path: Path) -> dict[str, str]:
    if not path.is_file() or path.is_symlink():
        return {}
    return _restricted_javadocs(path.read_text(encoding="utf-8", errors="replace"), path.stem)


def _javadoc_permission(event: dict[str, Any], state_directory: Path) -> str:
    grant = _marker_path(event, state_directory).with_suffix(".javadoc")
    turn = event.get("turn_id")
    if event["hook_event_name"] == "UserPromptSubmit":
        grant.unlink(missing_ok=True)
        match = re.fullmatch(r"Allow private Javadoc: ([^#\r\n]+\.java)#([\w$.,]+)", event.get("prompt", "").strip())
        if turn and match:
            root = _run_git(Path(event["cwd"]), "rev-parse", "--show-toplevel")
            path = Path(match[1])
            if root and not path.is_absolute() and ".." not in path.parts:
                target = Path(os.fsdecode(root.rstrip(b"\r\n"))) / path
                grant.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
                grant.write_text(json.dumps([turn, f"{target}#{match[2]}"]), encoding="utf-8")
    elif turn and grant.is_file():
        approved_turn, target = json.loads(grant.read_text(encoding="utf-8"))
        if turn == approved_turn and re.fullmatch(r"[\w$.,]+", target.rpartition("#")[2]):
            return target
    return ""


def _blocked_javadoc(target: str) -> dict[str, str]:
    member = target.rpartition("#")[2]
    if "(" in member or "enum:" in member:
        return {"decision": "block", "reason": f"Do not add Javadoc to {target}. Restore the original comment or remove the addition."}
    return {"decision": "block", "reason": f"Private field Javadoc requires explicit user authorization for {target}. Remove the addition or wait for user authorization."}


def _patch_javadoc(event: dict[str, Any], state_directory: Path) -> str:
    """Check visible patch hunks before writing. PostToolUse checks the actual files."""
    tool_input = event.get("tool_input")
    if not isinstance(tool_input, dict):
        return ""
    patch = tool_input.get("command") or tool_input.get("patch")
    if not isinstance(patch, str) or ".java" not in patch:
        return ""
    cwd = Path(event.get("cwd") or os.getcwd()) / (tool_input.get("workdir") or "")
    sections = PATCH_FILE_PATTERN.split(patch)
    for path, body in zip(sections[1::2], sections[2::2]):
        if not path.endswith(".java"):
            continue
        # Omitted lines can change the enclosing type between hunks.
        before, after = {}, {}
        partial = set()
        for hunk in re.split(r"(?m)^@@.*", body):
            lines = hunk.splitlines()
            before.update(_restricted_javadocs("\n".join(line[1:] for line in lines if line.startswith((" ", "-"))), Path(path).stem))
            updated = "\n".join(line[1:] for line in lines if line.startswith((" ", "+")))
            members = _restricted_javadocs(updated, Path(path).stem)
            after.update(members)
            if members and not re.search(r"\b(?:class|interface|record|enum)\s+" + re.escape(Path(path).stem) + r"\b", updated):
                partial.update(members)
        for member in _added_javadocs(before, after):
            file = (cwd / path).resolve()
            target = f"{file}#{member}"
            permission = _javadoc_permission(event, state_directory)
            if target == permission:
                continue
            # Only defer a possible nested match when the enclosing type is missing from the hunk.
            if member in partial and permission.startswith(f"{file}#") and permission.endswith("." + member):
                continue
            root = _path_git_root(file, {})
            if root and not _run_git(root, "check-ignore", "--", file.relative_to(root).as_posix()):
                return target
    return ""


def process_event(event: dict[str, Any], state_directory: Path) -> dict[str, str]:
    """Process one Codex hook event."""
    event_name = event.get("hook_event_name")
    if "UserPromptSubmit" == event_name:
        _javadoc_permission(event, state_directory)
        return {}
    if "PreToolUse" == event_name:
        if event.get("tool_name") == "apply_patch":
            try:
                blocked = _patch_javadoc(event, state_directory)
            except RuntimeError as error:
                return {"decision": "block", "reason": str(error)}
            if blocked:
                return _blocked_javadoc(blocked)
        _record_pre_tool_state(event, state_directory)
        return {}
    if "PostToolUse" == event_name:
        return _record_tool_change(event, state_directory) or {}
    if "Stop" != event_name:
        return {}
    marker_path = _marker_path(event, state_directory)
    message = event.get("last_assistant_message")
    if not marker_path.exists():
        return {}
    pending = _pending_state(marker_path)
    require_commit = pending["require_commit"]
    if pending.get("private_javadocs") and validate_paused_handoff(message):
        blocked = _check_javadocs(pending["private_javadocs"], _javadoc_permission(event, state_directory))
        if blocked:
            marker_path.write_text(json.dumps(pending), encoding="utf-8")
            return blocked
    passing_failures = validate_handoff(message, require_commit=require_commit)
    if not passing_failures:
        marker_path.unlink()
        return {}
    paused_failures = validate_paused_handoff(message)
    if not paused_failures:
        return {}
    return {"decision": "block", "reason": _continuation_reason(passing_failures, paused_failures, require_commit)}


def _record_pre_tool_state(event: dict[str, Any], state_directory: Path) -> None:
    if event.get("tool_name") not in SNAPSHOT_TOOL_NAMES:
        return
    snapshot_path = _snapshot_path(event, state_directory)
    snapshot_path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    snapshot = _repository_snapshot(event)
    if snapshot:
        snapshot["private_javadocs"] = {path: _file_javadocs(Path(path)) for path in snapshot["files"] if path.endswith(".java")}
    snapshot_path.write_text(json.dumps(snapshot), encoding="utf-8")


def _record_tool_change(event: dict[str, Any], state_directory: Path) -> dict[str, str] | None:
    if event.get("tool_name") not in SNAPSHOT_TOOL_NAMES:
        return
    snapshot_path = _snapshot_path(event, state_directory)
    try:
        before = json.loads(snapshot_path.read_text(encoding="utf-8"))
    except (OSError, TypeError, ValueError, json.JSONDecodeError):
        _mark_pending(event, state_directory)
        return
    finally:
        snapshot_path.unlink(missing_ok=True)
    after = _repository_snapshot(event)
    if not isinstance(before, dict) or after is None or before.get("root") != after.get("root"):
        _mark_pending(event, state_directory)
        return
    before_files = before.get("files", {})
    after_files = after.get("files", {})
    if not isinstance(before_files, dict) or not isinstance(after_files, dict):
        _mark_pending(event, state_directory)
        return
    for path in before_files.keys() - after_files.keys():
        after_files[path] = _path_digest(Path(path))
    changed_paths = {
        each for each in before_files.keys() | after_files.keys()
        if before_files.get(each) != after_files.get(each)
    }
    if not changed_paths:
        return
    pending = _pending_state(_marker_path(event, state_directory)).get("private_javadocs", {})
    previous = before.get("private_javadocs", {})
    originals = {path: pending.get(path, previous.get(path, before["root"])) for path in changed_paths if path.endswith(".java")}
    removed = {before_files[path]: path for path in originals if path in before_files and not Path(path).exists()}
    for path in list(originals):
        source = removed.pop(after_files.get(path), None)
        if source:
            if source in pending:
                originals[path] = pending[source]
            else:
                del originals[path]
    blocked = _check_javadocs(originals, _javadoc_permission(event, state_directory))
    if blocked:
        pending.update(originals)
    else:
        for path in originals:
            pending.pop(path, None)
    _mark_pending(event, state_directory, _requires_commit_message(changed_paths), pending)
    return blocked


def _check_javadocs(originals: dict[str, Any], permission: str) -> dict[str, str] | None:
    # Clean files omitted from a shell snapshot carry their Git root until the batch read succeeds.
    try:
        current = {path: _file_javadocs(Path(path)) for path in originals}
        missing = defaultdict(list)
        for path, original in originals.items():
            if isinstance(original, str) and (any(current[path].values()) or not Path(path).exists()) and Path(path).is_relative_to(original) and "\n" not in path:
                missing[Path(original)].append(path)
        for root, paths in missing.items():
            queries = "".join(f"HEAD:{Path(path).relative_to(root).as_posix()}\n" for path in paths)
            data = _run_git(root, "cat-file", "--batch", input_data=os.fsencode(queries))
            if data is None:
                raise OSError("Unable to read original Java files")
            blobs = BytesIO(data)
            removed = set()
            for path in paths:
                header = blobs.readline().split()
                if len(header) == 3 and header[1] == b"blob":
                    source = blobs.read(int(header[2]))
                    if not Path(path).exists():
                        removed.add(hashlib.sha256(source).digest())
                    else:
                        originals[path] = _restricted_javadocs(source.decode("utf-8", errors="replace"), Path(path).stem)
                    blobs.read(1)
                else:
                    originals[path] = {}
            for path in paths:
                if removed and current[path]:
                    digest = hashlib.sha256(Path(path).read_bytes()).digest()
                    if digest in removed:
                        originals[path] = current[path]
                        removed.remove(digest)
    except OSError:
        return {"decision": "block", "reason": "Could not compare restricted Javadoc. Verify the affected files before handoff."}
    blocked = None
    for path, members in current.items():
        original = originals[path] if isinstance(originals[path], dict) else {}
        for member in _added_javadocs(original, members):
            target = f"{path}#{member}"
            if target == permission:
                original[member] = members[member]
                originals[path] = original
            elif not blocked:
                blocked = _blocked_javadoc(target)
    return blocked


def _requires_commit_message(paths: set[str]) -> bool:
    return any(Path(path).suffix.lower() not in COMMIT_EXEMPT_SUFFIXES for path in paths)


def _mark_pending(event: dict[str, Any], state_directory: Path, require_commit: bool = True, unresolved: dict[str, Any] | None = None) -> None:
    marker_path = _marker_path(event, state_directory)
    marker_path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    pending = _pending_state(marker_path)
    pending["require_commit"] |= require_commit
    if unresolved is not None:
        pending["private_javadocs"] = unresolved
    marker_path.write_text(json.dumps(pending), encoding="utf-8")


def _pending_state(marker_path: Path) -> dict[str, Any]:
    if not marker_path.exists():
        return {"require_commit": False}
    content = marker_path.read_text(encoding="utf-8")
    return json.loads(content) if content else {"require_commit": True}


def _marker_path(event: dict[str, Any], state_directory: Path) -> Path:
    session_id = event.get("session_id")
    if not isinstance(session_id, str) or not session_id:
        raise ValueError("Codex hook input is missing session_id")
    marker_name = hashlib.sha256(session_id.encode("utf-8")).hexdigest()
    return state_directory / f"{marker_name}.pending"


def _snapshot_path(event: dict[str, Any], state_directory: Path) -> Path:
    tool_use_id = event.get("tool_use_id")
    if not isinstance(tool_use_id, str) or not tool_use_id:
        raise ValueError("Codex hook input is missing tool_use_id")
    session_name = _marker_path(event, state_directory).stem
    tool_name = hashlib.sha256(tool_use_id.encode("utf-8")).hexdigest()
    return state_directory / f"{session_name}.{tool_name}.before.json"


def _repository_snapshot(event: dict[str, Any]) -> dict[str, Any] | None:
    cwd = event.get("cwd")
    base_directory = Path(cwd) if isinstance(cwd, str) and cwd else None
    tool_input = event.get("tool_input")
    workdir = tool_input.get("workdir") if isinstance(tool_input, dict) else None
    if isinstance(workdir, str) and workdir:
        directory = Path(workdir)
        if not directory.is_absolute():
            directory = (base_directory or Path(os.getcwd())) / directory
    else:
        directory = base_directory or Path(os.getcwd())
    root_result = _run_git(directory, "rev-parse", "--show-toplevel")
    if root_result is None:
        selected = directory.resolve()
        if any((parent / ".git").exists() for parent in (selected, *selected.parents)):
            return None
    if root_result is None and base_directory is not None and directory != base_directory:
        root_result = _run_git(base_directory, "rev-parse", "--show-toplevel")
    root = None
    files = {}
    if root_result is not None:
        line_ending = b"\r\n" if os.name == "nt" and root_result.endswith(b"\r\n") else b"\n"
        root = Path(root_result.removesuffix(line_ending).decode("utf-8", errors="surrogateescape")).resolve()
        status = _run_git(root, "status", "--porcelain=v1", "-z", "--untracked-files=all")
        if status is None:
            return None
        files = {str(root / path): _path_digest(root / path) for path in _status_entries(status)}
    if "apply_patch" == event.get("tool_name") and isinstance(tool_input, dict):
        patch = tool_input.get("command") or tool_input.get("patch")
        if isinstance(patch, str):
            targets = set()
            for path in PATCH_FILE_PATTERN.findall(patch):
                target = Path(path)
                if not target.is_absolute():
                    target = directory / target
                target = target.parent.resolve() / target.name
                targets.add(target)
                if target.is_symlink():
                    targets.add(target.resolve())
            listed_paths = _git_listed_paths(targets, root)
            if listed_paths is None:
                return None
            for target in listed_paths:
                files[str(target)] = _path_digest(target)
    return {"root": str(root) if root is not None else None, "files": files}


def _git_listed_paths(paths: set[Path], root: Path | None) -> set[Path] | None:
    roots = {root: root} if root is not None else {}
    try:
        repositories = {_path_git_root(path, roots) for path in paths}
    except RuntimeError:
        return None
    repositories.discard(None)
    listed = set()
    for repository in repositories:
        result = _run_git(repository, "ls-files", "--cached", "--others", "--exclude-standard", "--full-name", "-z")
        if result is None:
            return None
        listed_paths = (repository / os.fsdecode(path) for path in result.split(b"\0") if path)
        listed.update(paths.intersection(listed_paths))
    return listed


def _path_git_root(path: Path, roots: dict[Path, Path | None]) -> Path | None:
    pending = []
    for directory in path.parents:
        if directory in roots:
            root = roots[directory]
            break
        pending.append(directory)
        if (directory / ".git").exists():
            result = _run_git(directory, "rev-parse", "--show-toplevel")
            if result is None:
                raise RuntimeError("Unable to inspect declared Git repository")
            line_ending = b"\r\n" if os.name == "nt" and result.endswith(b"\r\n") else b"\n"
            root = Path(result.removesuffix(line_ending).decode("utf-8", errors="surrogateescape")).resolve()
            break
    else:
        root = None
    roots.update(dict.fromkeys(pending, root))
    return root


def _run_git(cwd: Path, *arguments: str, input_data: bytes | None = None) -> bytes | None:
    try:
        result = subprocess.run(
            ["git", "-C", str(cwd), *arguments], check=False, stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL, timeout=3, input=input_data,
        )
    except (OSError, subprocess.TimeoutExpired):
        return None
    return result.stdout if 0 == result.returncode else None


def _status_entries(status: bytes) -> dict[str, str]:
    records = status.split(b"\0")
    result: dict[str, str] = {}
    index = 0
    while index < len(records):
        record = records[index]
        index += 1
        if len(record) < 4:
            continue
        state = record[:2].decode("ascii", errors="replace")
        path = record[3:].decode("utf-8", errors="surrogateescape")
        result[path] = state
        if ("R" in state or "C" in state) and index < len(records):
            original = records[index].decode("utf-8", errors="surrogateescape")
            index += 1
            result[original] = state
    return result


def _path_digest(path: Path) -> str:
    try:
        mode = path.lstat().st_mode
        if path.is_symlink():
            value = os.readlink(path).encode("utf-8", errors="surrogateescape")
        elif path.is_file():
            value = path.read_bytes()
        else:
            value = b"<missing>"
    except OSError:
        mode = 0
        value = b"<unreadable>"
    return hashlib.sha256(f"{mode}:".encode("ascii") + value).hexdigest()


def validate_handoff(message: Any, require_commit: bool = True) -> list[str]:
    """Return every missing or invalid successful handoff element."""
    failures = _validate_handoff_evidence(message, frozenset({PASSING_RESULT}), require_review=True)
    if not isinstance(message, str):
        return failures
    statuses = _field_values(message, "Task Status")
    results = _field_values(message, "Review Result")
    legacy_passing_review = not statuses and results == [PASSING_RESULT]
    if ["Completed"] != statuses and not legacy_passing_review:
        failures.append("exactly one Task Status: Completed or legacy Review Result: Mergeable")
    if require_commit and not _field_value(message, "Commit Message"):
        failures.append("nonempty Commit Message")
    return failures


def validate_paused_handoff(message: Any) -> list[str]:
    """Return every missing or invalid user-blocked handoff element."""
    failures = _validate_handoff_evidence(message, PAUSED_RESULTS | {PASSING_RESULT})
    if not isinstance(message, str):
        return failures
    statuses = _field_values(message, "Task Status")
    if ["Awaiting User"] != statuses:
        failures.append("exactly one Task Status: Awaiting User")
    if not _field_value(message, "Required User Action"):
        failures.append("Required User Action")
    if _field_values(message, "Commit Message"):
        failures.append("Commit Message must be omitted while awaiting the user")
    return failures


def _validate_handoff_evidence(message: Any, allowed_results: frozenset[str], require_review: bool = False) -> list[str]:
    if not isinstance(message, str) or not message.strip():
        return ["nonempty handoff"]
    failures = []
    results = _field_values(message, "Review Result")
    if results and (len(results) != 1 or results[0] not in allowed_results):
        failures.append("exactly one allowed Review Result when declared")
    if require_review and not results:
        failures.append("exactly one Review Result: Mergeable")
    reports = _markdown_review_reports(message)
    if results and len(reports) != 1:
        failures.append("one complete review report in a markdown-labelled fenced block")
    if require_review and len(reports) == 1:
        for section in ("Result", "Evidence", "Coverage"):
            if not _section_content(reports[0], f"### {section}"):
                failures.append(f"review {section}")
        if _field_values(reports[0], "Commit Message"):
            failures.append("Commit Message must be separate from the review report")
    if not require_review and not _field_value(message, "Evidence") and not _section_content(message, "### Evidence"):
        failures.append("Evidence")
    return failures


def _markdown_review_reports(message: str) -> list[str]:
    result = []
    fence = ""
    language = ""
    content = []
    for line in message.splitlines():
        if fence:
            if re.fullmatch(rf" {{0,3}}{re.escape(fence[0])}{{{len(fence)},}}[ \t]*", line):
                report = "\n".join(content)
                if language == "markdown" and _field_values(report, "Review Result"):
                    result.append(report)
                fence = ""
            else:
                content.append(line)
            continue
        opening = FENCE_OPEN_PATTERN.fullmatch(line)
        if opening and not (opening.group("fence").startswith("`") and "`" in opening.group("info")):
            fence = opening.group("fence")
            language = opening.group("info").strip()
            content = []
    return result


def _field_values(message: str, label: str) -> list[str]:
    result: list[str] = []
    pattern = re.compile(FIELD_PATTERN.format(label=re.escape(label)), re.IGNORECASE)
    for line in message.splitlines():
        normalized = FIELD_PREFIX_PATTERN.sub("", line, count=1).strip()
        emphasis_size = len(normalized) - len(normalized.lstrip("*"))
        if emphasis_size and normalized.endswith("*" * emphasis_size):
            normalized = normalized[emphasis_size:-emphasis_size].strip()
        match = pattern.fullmatch(normalized)
        if match:
            result.append(match.group("value").strip())
    return result


def _section_content(review: str, heading: str) -> str:
    lines = review.splitlines()
    try:
        start = next(index for index, line in enumerate(lines) if line.strip() == heading) + 1
    except StopIteration:
        return ""
    content = []
    for line in lines[start:]:
        if line.strip().startswith("### "):
            break
        if line.strip() and not FENCE_PATTERN.fullmatch(line.strip()):
            content.append(line.strip())
    return "\n".join(content)


def _field_value(message: str, label: str) -> str:
    values = _field_values(message, label)
    value = values[0] if values else ""
    return "" if FENCE_PATTERN.fullmatch(value) else value


def _continuation_reason(passing_failures: list[str], paused_failures: list[str], require_commit: bool) -> str:
    passing = ", ".join(passing_failures)
    paused = ", ".join(paused_failures)
    commit_requirement = " with a nonempty Commit Message" if require_commit else ""
    return (
        f"The file-writing task has an unresolved handoff. Report Task Status: Completed{commit_requirement} after required checks and full review. "
        f"Passing handoff failures: {passing}. "
        "Completion requires one actual Review Result: Mergeable report in a markdown-labelled fenced block with Result, Evidence and Coverage. "
        "If an exact user decision, authority, or unavailable evidence blocks continuation, report "
        f"Task Status: Awaiting User with Evidence and Required User Action; pause failures: {paused}."
    )


def main() -> int:
    """Read a Codex hook event and write its JSON result."""
    try:
        event = json.load(sys.stdin)
        if not isinstance(event, dict):
            raise ValueError("Codex hook input must be a JSON object")
        state_directory = Path(tempfile.gettempdir()) / "shardingsphere-codex-code-handoff"
        result = process_event(event, state_directory)
    except (OSError, TypeError, ValueError, json.JSONDecodeError):
        result = {
            "decision": "block",
            "reason": "The code handoff validator failed closed. Inspect the project hook before stopping.",
        }
    json.dump(result, sys.stdout)
    return 0


if __name__ == "__main__":
    sys.exit(main())
