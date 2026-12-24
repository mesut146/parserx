# C++ output

parserx can emit C++ for the lexer and for all three parser backends. C++ output is
selected with `-lang cpp`.

## Supported commands

```
-lexer  -lldfa  -rdp  -lr1  -lalr1  -ielr
```

The FSM/text commands (`-dfa`, `-nfa`, `-nfa2dfa`, `-regex`, `-left`, `-epsilon`) are
language independent.

## Generated files

`-lexer`:

```
Lexer.h  Lexer.cpp  Token.h  Token.cpp
```

`-lldfa` (recursive descent parser) and `-rdp` (ordered-choice backtracking parser):

```
Lexer.h  Lexer.cpp  Token.h  Token.cpp
Tokens.h  TokenStream.h
Ast.h  Ast.cpp
Parser.h  Parser.cpp
```

`-lr1` / `-lalr1` / `-ielr` (table driven parser):

```
Lexer.h  Lexer.cpp  Token.h  Token.cpp
Symbols.h  Node.h
Parser.h  Parser.cpp
```

The class names can be changed with `-lexerClass`, `-tokenClass`, `-parserClass` and
`-astClass`. Generated code requires C++17.

## Namespaces

Use `-namespace <name>` to wrap all generated declarations in a namespace:

```
java -jar parserx.jar -lldfa -lang cpp -namespace calc -out ./calc examples/calc.g
```

```cpp
#include "Parser.h"

calc::Lexer lexer(std::cin);
calc::Parser parser(lexer);
calc::Ast::E* tree = parser.E();
```

Without `-namespace`, everything is emitted in the global namespace.

## Example

Grammar `calc.g`:

```
token{
 PLUS: "+";
 NUM: [0-9]+;
 WS: [ \t\r\n]+ -> skip;
}

%start: E;
E: E "+" E %left | NUM;
```

Generate and build:

```sh
java -jar parserx.jar -lldfa -lang cpp -out ./calc examples/calc.g
g++ -std=c++17 -o calc main.cpp calc/Parser.cpp calc/Ast.cpp calc/Lexer.cpp calc/Token.cpp
```

`main.cpp`:

```cpp
#include "calc/Parser.h"
#include <iostream>
#include <sstream>

int main() {
    std::istringstream in("1+2+3");
    Lexer lexer(in);
    Parser parser(lexer);
    std::cout << parser.E()->toString() << std::endl;
}
```

The same works for the LR backends, with `Parser::parse()` as the entry point and a
CST `Node` as result.

## Actions and lexer members

`@{ ... }@` actions and `lexerMembers{ ... }` are copied verbatim into the generated
lexer, so with `-lang cpp` they must be C++:

```
lexerMembers{
  int count = 0;
}

token{
  A: "ab" @{ count++; }@ -> skip;
  B: "ac";
  WS: [ \t\r\n]+ -> skip;
}
```

## Notes and limitations

- `-test` is only supported for Java output; for C++ it prints a warning and is skipped.
- `-package` is a Java option; use `-namespace` for C++.
- In the generated AST, all rule and alternative classes derive from a generated `Node`
  base class with a `parent` pointer. Alternative classes also keep a typed `holder`
  pointer to their owning rule node, and the parser links child nodes to their parents
  as it builds the tree.
- Modes, `skip`, `more`, token actions and lexer members are supported by the C++
  lexer. The C++ namespace of the generated code is controlled by `-namespace`.
- The C++ lexer reads the whole input into memory before lexing.
