+++
title = "Code of Conduct"
weight = 2
chapter = true
+++

The following code of conduct is based on full compliance with the [Apache Software Foundation Code of Conduct](https://www.apache.org/foundation/policies/conduct.html).

## Development Philosophy

- **Dedication** Maintain responsibility and reverence, continuously crafting with artisanal spirit.
- **Readability** Code and names must express their intent clearly and unambiguously so they can be understood by reading rather than debugging.
- **Cleanliness** Embrace the concepts from "Refactoring" and "Clean Code", pursuing clean and elegant code.
- **Consistency** Maintain complete consistency in code style, naming, and usage patterns.
- **Simplicity** Minimalist code, expressing the most correct meaning with the least code. Highly reusable, with no duplicate code or configuration. Delete unused code promptly.
- **Abstraction** Clear hierarchy division and reasonable concept extraction. Keep methods, classes, packages, and modules at the same abstraction level.
- **Excellence** Reject randomness, ensuring every line of code, every letter, and every space has its existential value.

## Code Submission Guidelines

- Ensure all steps in the build process complete successfully, including: Apache license header check, Checkstyle check, compilation, unit tests, etc. Build process command: `./mvnw clean install -B -T1C -Pcheck`.
- Unify code style through Spotless, execute `./mvnw spotless:apply -Pcheck` to format code.
- Ensure coverage is not lower than the master branch, except for simple `getter /setter` methods, unit tests need full coverage.
- Keep each commit small, complete, and independently verifiable. Split a change into multiple commits when it contains independent objectives.
- If you use IDEA, you can import `src/resources/idea/code-style.xml` to maintain code style consistency.
- If you use IDEA, you can import `src/resources/idea/inspections.xml` to detect potential code issues.

## Coding Standards

- No line breaks are needed if each line of code does not exceed 200 characters.
- There should be no meaningless blank lines. Please extract private methods instead of using blank line spacing for overly long method bodies or logically closed code segments.
- Naming conventions:
    - Class and method names should avoid abbreviations, some variable names can use abbreviations.
        - Variable name `arguments` abbreviated as `args`;
        - Variable name `parameters` abbreviated as `params`;
        - Variable name `environment` abbreviated as `env`;
        - Variable name `properties` abbreviated as `props`;
        - Variable name `configuration` abbreviated as `config`.
    - Proper noun abbreviations of three characters or less use uppercase, abbreviations over three characters use camelCase.
        - Examples of class and method name abbreviations with three characters or less: SQL92Lexer, XMLTransfer, MySQLAdminExecutorCreator;
        - Examples of class and method name abbreviations over three characters: JdbcUrlAppender, YamlAgentConfigurationSwapper;
        - Variables should use lowercase camelCase: mysqlAuthenticationMethod, sqlStatement, mysqlConfig.
    - Local variables meeting the following conditions should be named according to these rules:
        - Except for directly returning method parameters, return variables should be named `result`;
        - Use `each` to name loop variables in loops;
        - Use `entry` instead of `each` in maps;
        - Captured exception names should be named `ex`;
        - When capturing exceptions and doing nothing, the exception name should be named `ignored`.
    - Method parameter names are forbidden from using `result`, `each`, `entry`.
    - Utility class names should be named `xxUtils`.
    - Configuration files use `Spinal Case` naming (a special `Snake Case` that uses `-` to separate words).
- Extract code that requires explanatory comments into small methods, and use method names to express the intent.
- For `equals`, `==` and `!=`, place the constant or literal on the left and the variable or expression on the right.
- For `<`, `<=`, `>` and `>=`, place the variable or expression on the left and the constant or literal on the right.
- Avoid using `this` modifier except for assignment statements where constructor parameters have the same name as global variables.
- Local variables must not be declared as `final`, including ordinary local variables, `for` loop variables, enhanced `for` loop variables and try-with-resources resources.
- Lambda parameters should not be marked as `final`.
- Declare every production class `final` unless it is an abstract class intended for inheritance.
- Extract nested loops into separate methods.
- The order of member variable definitions and parameter passing should remain consistent across all classes and methods.
- Use guard clauses for invalid inputs, missing states and exceptional conditions so that the normal execution path uses positive conditions and minimal nesting.
- Access control for classes and methods should be minimal.
- Private methods used by a method should immediately follow that method. If there are multiple private methods, they should be written in the same order as they appear in the original method.
- Method parameters and return values must not be `null` by default.
- Allow `null` only when an existing API, SPI or framework contract explicitly uses it to represent absence, and document its meaning with `@Nullable` or JAVADOC.
- Method parameters must not use `Optional`.
- Use Lombok for boilerplate constructors, getters, setters and log variables only when the generated signature, visibility and behavior match the manual implementation.
- Keep a manual implementation when it contains validation, business logic, documentation, compatibility or framework semantics.
- When the expected number of elements is known before creating a mutable collection, set a sufficient initial capacity with a capacity argument or a constructor that accepts an existing collection.
- Use a ternary operator when each `if`/`else` branch contains only a return statement or assigns the same variable; otherwise, use `if`/`else`.
- Use `@HighFrequencyInvocation` to mark high-frequency production code whose performance behavior requires focused review.
    - Code is high-frequency when its work repeats as throughput grows under a supported normal workload, including SQL execution, metadata queries, transaction operations, or Pipeline data-unit processing. A method need not run for every SQL request; repeated work inside a method invoked only once also counts.
    - Judge external APIs by supported normal per-request use and internal helpers by actual call paths. Missing repository callers, a construction or closing role, and theoretical repeatability are not conclusive on their own; leave the result uncertain when evidence is insufficient.
    - Annotate a class, method or constructor at the smallest accurate scope that covers the high-frequency behavior.
        - On a class, the rules apply to the implementations of all methods and constructors in that class.
        - On a method or constructor, the rules apply to that implementation and the same-class private methods it calls.
        - A class annotation remains acceptable when all methods and constructors not generated by Lombok are high-frequency, even if Lombok-generated members are low-frequency.
    - Set `canBeCached = true` only when the annotated target is a cacheable resource intended for reuse.
    - Within the high-frequency scope, do not perform expensive operations that can be precomputed, cached, reused or moved out of the high-frequency path. Retain an expensive operation only when its result depends on the current operation or data unit and it cannot be moved without changing correctness or lifecycle. Expensive operations include repeated I/O, blocking waits, reflection, parsing, serialization, full scans, and creation of large objects or many objects.
    - Within the high-frequency scope:
        - Do not use the Java Stream API;
        - Do not concatenate strings with `+`;
        - Do not call `LinkedList#get(int)`.
- Comments & Logging standards:
    - Logs and comments must be in English.
    - Comments can only contain JAVADOC, TODO and FIXME.
    - Public classes and methods must have JAVADOC. JAVADOC for user-facing APIs and SPIs needs to be clear and comprehensive. Other classes, methods, and methods overriding parent classes do not need JAVADOC.
    - Constructor JAVADOC must not be added by default. It is allowed only when it documents non-obvious behavior, compatibility constraints, side effects, or public API semantics not expressed by the class contract.

## Unit Testing Standards

- Test code and production code need to follow the same coding standards, except for class finality.
- Classes whose names end with `Test` must not be declared `final`.
- Unit tests need to follow the AIR (Automatic, Independent, Repeatable) design philosophy.
    - Automatic: Unit tests should be fully automated, not interactive. Manual inspection of output results is forbidden, use of `System.out`, `log`, etc. is not allowed, assertions must be used for verification.
    - Independent: Forbid mutual calls between unit test cases, forbid dependency on execution order. Each unit test can run independently.
    - Repeatable: Unit tests cannot be affected by the external environment and can be executed repeatedly.
- Unit tests need to follow the BCDE (Border, Correct, Design, Error) design principles.
    - Border testing: Get expected results through boundary inputs such as loop boundaries, special values, data order, etc.
    - Correctness testing: Get expected results through correct inputs.
    - Reasonable design: Combined with production code design, design high-quality unit tests.
    - Error tolerance testing: Get expected results through incorrect inputs such as illegal data, exception flows, etc.
- Unit tests must exercise behavior through public APIs only. Reflection-based invocation of private members is forbidden. If tests must access fields via reflection, use `Plugins.getMemberAccessor()` and limit reflection to `Field` access only.
- Tests that modify static state must restore the original state after each test.
- Obtain SPI implementations through the project loader by default. If the class under test implements `TypedSPI` or `DatabaseTypedSPI`, instantiate it through `TypedSPILoader` or `DatabaseTypedSPILoader`, not with `new`.
- Do not write separate tests for methods that only return constants, directly return fields, or simply delegate calls.
- Every unit-test class must directly test a corresponding production class and be named `<ProductionClassName>Test`, using the exact simple name of the production class. This class-name rule is mandatory and is independent of scenario-focused test-method naming.
- When a production method is covered by only one test case, name that test method `assert<MethodName>` without extra suffixes, and prefer isolating one public production method per dedicated test method; when practical, keep test method ordering aligned with the corresponding production methods.
- Keep test names concise and scenario-focused; avoid `ReturnsXXX` and wording that restates the expected result instead of naming the scenario.
- Assertions must directly express the tested contract. Use `not` or `containsString` only when the contract requires inequality or substring matching; do not use them when an exact value or a more specific matcher is available.
- Default to direct Mockito mocks. Use a private helper only for repeated local setup and a standalone fixture only for a stable external or packaged test boundary. Give fixtures the narrowest practical visibility, keep them in the nearest owning test package or module, and do not create cross-module test APIs for convenience. Delete or inline thin mock wrappers.
- Data assertion standards should follow:
    - When the expected value is a boolean literal or constant, assertions must use `assertTrue` or `assertFalse`.
    - When the expected value is a boolean variable, assertions must use `assertThat(actual, is(expected))`.
    - Null value assertions should use `assertNull` and `assertNotNull`;
    - Non-boolean, non-null value equality assertions must use `assertThat(actual, is(expected))`;
    - Type assertions must use `assertThat(actual, isA(ExpectedType.class))`;
    - Reference identity assertions must use `assertThat(actual, sameInstance(expected))`;
    - Reference non-identity assertions must use `assertThat(actual, not(sameInstance(expected)))`;
- The actual values in test cases should be named actual XXX, and expected values should be named expected XXX.
- Using `mock` should follow the following specifications:
    - Mock databases, caches, registries, network calls, time, and other heavy external dependencies instead of connecting to external environments.
    - Mock objects with more than two levels of nesting when they are unrelated to the behavior under test; do not construct deep unrelated object graphs.
    - Prefer `AutoMockExtension` and its static or construction mocking support. Use direct `mockStatic` or `mockConstruction` only when the extension cannot apply and the reason is recorded; scope it with try-with-resources. When a class is listed in `@StaticMockSettings`, do not call `mockStatic` or `mockConstruction` for it; stub it through `when(...)`.
    - Do not mix Mockito matchers with raw arguments in one invocation.
    - When verifying only one call, there's no need to use `times(1)` parameter, the single-parameter method of `verify` is sufficient.
- Do not stub methods or verify interactions that do not affect the behavior or result being tested. Omit stubbing when Mockito's default return value is sufficient.
- For deep chained interactions, use Mockito’s `RETURNS_DEEP_STUBS` instead of layering intermediate mocks.
- Test data should use standardized prefixes (e.g., `foo_`/`bar_`) to clearly identify their test purpose
- Use `PropertiesBuilder` simplify `Properties` building.
- Parameterized tests:
    - Parameterized test display names must distinguish test scenarios;
    - Provide at least three meaningful argument sets for each parameterized test;
    - Only combine cases that invoke the same method under test and use the same form of assertion.

## SQL Parsing Standards

### Maintenance Standards

- The `G4` grammar files and `SQLVisitor` implementation classes involved in the SQL parsing module need to be marked with differential code according to the following database relationships. When database A does not provide corresponding database drivers and protocols, but directly uses database B's drivers and protocols, database A can be considered a branch database of database B.
  Usually branch databases will directly use the SQL parsing logic of the trunk database, but to adapt to the unique syntax of branch databases, some branch databases will copy from the trunk database and maintain their own SQL parsing logic. At this time, for the unique syntax of branch databases, comments need to be used for marking, and other parts need to be consistent with the implementation of the trunk database;

  | Trunk Database | Branch Database |
  |----------------|-----------------|
  | MySQL          | MariaDB, Doris  |
  | PostgreSQL     | -               |
  | openGauss      | -               |
  | Oracle         | -               |
  | SQLServer      | -               |
  | ClickHouse     | -               |
  | Hive           | -               |
  | Presto         | -               |
  | SQL92          | -               |

- Differential code marking syntax, replace `{DatabaseType}` with the database type uppercase name when adding, for example: `DORIS`.
    - Add syntax: `// {DatabaseType} ADDED BEGIN` and `// {DatabaseType} ADDED END`;
    - Modify syntax: `// {DatabaseType} CHANGED BEGIN` and `// {DatabaseType} CHANGED END`.

### G4 Standards

- General formatting
    - These conventions apply to lexer and parser rule definitions, including those in combined grammars, except in `Alphabet.g4`.
      They do not apply to declarations such as `grammar`, `import` and `mode` or to embedded Java code.
    - Write the rule name on its own line without indentation.
      For a `fragment` rule, put the modifier and the rule name on the same line, as in `fragment A`.
    - On the next line, indent `:` by 4 spaces and follow it with one space.
    - Align continuation lines in the rule body with the first element after `:`.
    - When a top-level alternative starts on a new line, align `|` with `:` and follow `|` with one space.
    - Place the terminating `;` on its own line, aligned with `:`.
    - Leave one blank line between adjacent rules, with no spaces or tabs on that line.
- `Alphabet.g4` formatting
    - Write `FOR_GENERATOR` on one line and leave one blank line before the first fragment.
    - Write one fragment per line with no blank lines between fragments.
    - List `A` through `Z` in alphabetical order, followed by `UL_` and any dialect-specific fragments.
    - Use three spaces after `:` for letter fragments and one for other fragments to align the letter sets with the underscore literal.
- Lexical parsing specifications
    - Rule names use uppercase letters. If the name consists of multiple words, use `underscore` separation. `DataType` and `Symbol` rule names end with `underscore`. Rules with the same name as ANTLR built-in variables or keywords add `underscore` at the end for distinction.
    - Rules not exposed externally use `fragment`, `fragment` defined rules need to be declared after the rules they serve.
    - Define common keywords in `Keyword.g4` and dialect-specific keywords in the corresponding dialect's keyword file, such as `MySQLKeyword.g4`.
- Syntax parsing specifications
    - Use Java-style `lowerCamelCase` for rule names.
    - Limit each line of a parser rule body to 200 characters, including indentation and separators.
      Any number of alternatives, including keywords and rule references, may share a line within this limit.
      Wrap long lists of alternatives before `|`.
    - Define an independent grammar file for each SQL statement type, file name consists of `database name` + `statement type name` + `Statement`. For example: `MySQLDQLStatement.g4`.

## GitHub Action Standards

- Workflow file names end with `.yml`.
- Workflow file names consist of lowercase letters of `trigger method-execution operation`. For example: `nightly-check.yml`. pull_request triggered tasks omit the trigger method, for example: `check.yml`.
- Trigger methods include: pull_request (no prefix), nightly, schedule.
- Execution operations include: check, ci, e2e, build, report.
- The top-level `name` of a Workflow should convey the same meaning as the file name.
  Group words by meaning, such as the trigger method and the operation performed.
  Use a hyphen (`-`) with one space on each side to separate groups.
  Separate words within a group with one space.
  Capitalize the first letter of each word and preserve the standard capitalization of abbreviations.
  For example, the top-level `name` in `nightly-e2e-operation.yml` is `Nightly - E2E Operation`.
- The `name` attribute under Step should describe the function of the step, with the first letter of each word capitalized and prepositions in lowercase. For example: `Build Project with Maven`.
- The `job` attribute naming in Workflow must be unique within the Workflow.
- Every job that uses a matrix must set `max-parallel: 15` under `strategy`.
- Every job that specifies `runs-on` must set `timeout-minutes` to at most 180 (3 hours).
