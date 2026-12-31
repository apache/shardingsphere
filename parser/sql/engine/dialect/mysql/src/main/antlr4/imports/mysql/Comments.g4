/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

lexer grammar Comments;

import Symbol;

BLOCK_COMMENT
    : '/*' { _input.LA(1) != '!' }? .*? '*/' -> channel(HIDDEN)
    ;

EXECUTABLE_COMMENT_START
    : '/*!' [0-9]* -> channel(HIDDEN)
    ;

EXECUTABLE_COMMENT_END
    : '*/' -> channel(HIDDEN)
    ;

INLINE_COMMENT
    : (('-- ' | '#') ~[\r\n]* ('\r'? '\n' | EOF) | '--' ('\r'? '\n' | EOF)) -> channel(HIDDEN)
    ;
