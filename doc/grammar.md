# Grammar language reference

A parserx grammar file describes both the lexer and the parser. It is a sequence of
sections, in this order (all optional except at least one token or rule):

```
include statements
lexerMembers block
token blocks
%start declaration
rule declarations
```

The grammar of the grammar language itself lives in `src/main/grammar/parserx.g`.

## Comments

```
// line comment
/* block
   comment */
```

## Includes

```
include "common.g";
```

The path is resolved against the current directory first, then against the directory of
the including file. Tokens and rules of the included grammar are merged into this one.
Every include is merged; multiple includes are allowed.

## Token definitions

```
token{
  PLUS: "+";
  NUM: [0-9]+;
}
```

Each token is `name: regex;`. A token name must be unique in its scope (global tokens,
or a mode block) and must not be `EOF`. A name declared in several modes is ambiguous
when it is referenced.

### Fragments

```
token{
  #LETTER: [a-zA-Z];
  #DIGIT: [0-9];
  IDENT: LETTER (LETTER | DIGIT | '_')*;
}
```

A `#` prefix marks a fragment: it is not a real token, it only exists to be referenced
by other token definitions. Recursive token references are rejected.

### Skip, more and modes

The optional `->` suffix controls what happens after the token matches:

```
token{
  WS: [ \r\n\t]+ -> skip;      // ignored by the parser
  STR: "\"" -> more;           // keep lexing, append to the same token
  LT: "<" -> in_tag;           // switch to mode in_tag
  GT: ">" -> DEFAULT;          // back to the default mode
}
```

- `skip` - the token is discarded (whitespace, comments).
- `more` - lexing continues and the next match is appended.
- `mode` - the lexer switches to that mode after the token.
- `mode, skip` (or `mode, more`) - two entries are allowed: a mode and a flag.
  `skip` and `more` are mutually exclusive.

Modes are declared as blocks inside a token block:

```
token{
  LT: "<" -> in_tag;
  in_tag{
    TAG_NAME: [a-zA-Z]+ -> attr_mode;
  }
  attr_mode{
    GT: ">" -> DEFAULT;
    WS: [ \t]+ -> skip;
  }
}
```

- The default mode is called `DEFAULT`.
- A token inside a mode block without `->` stays in that mode.
- A token outside any mode block returns to the default mode when matched.
- Mode names share no namespace with tokens.

## Lexer members

```
lexerMembers{
  int count = 0;
}
```

Code copied verbatim into the generated lexer class (field declarations, helper
methods...). It is language specific: Java for `-lang java`, C++ for `-lang cpp`.

## Actions

```
token{
  IF: "if" @{ count++; }@;
}
```

An action is attached to a regex element and runs when the token matches. Action code
is copied verbatim into the generated lexer, so it must be Java or C++ depending on the
target language.

## Rules

```
%start: expr;

expr: expr "+" term | term;
term: NUM | "(" expr ")";
```

A rule is `name: rhs;` where `rhs` is one or more sequences separated by `|`.

### Sequences

```
sequence: sub sub ... ["%left" | "%right"] ["#" label]
```

A sequence is a concatenation of regex elements, optionally followed by an
associativity directive and/or a `#label`.

### Regex elements

```
element := simple ("*" | "+" | "?")? action?
         | name "=" simple ("*" | "+" | "?")? action?
```

- `r*` - zero or more, `r+` - one or more, `r?` - optional
- `name = r` - give the matched value a variable name (used by AST generation)

```
simple := group | name | string | bracket | until | dot | epsilon | shortcut | call
```

### Groups

```
a (b | c+) d
```

### Epsilon

`%empty`, `%epsilon` or `ε`:

```
rule: a (b | c | %epsilon);
```

### Strings and characters

```
stmt: "if" "(" expr ")" stmt;
stmt2: 'if' '(' expr ')' stmt;
```

In rules, a string literal is replaced by the token whose regex is exactly that
literal, so the token must be declared:

```
token{
  IF: "if";
  LP: "(";
  RP: ")";
}
```

### Character ranges (tokens only)

Inside a token definition, `[...]` describes a character set:

```
ID: [a-zA-Z_] [a-zA-Z0-9_]*;
WS: [ \t\r\n]+;
NOT_NEWLINE: [^\n];
HEX: [0-9a-f];
```

Ranges (`a-z`), single characters, negation (`^`), and escape sequences
(`\n`, `\t`, `\\`, `\]`, `\uXXXX`) are supported.

### Dot

`.` matches any character (token definitions).

### Until

`~r` matches characters until `r` matches. The node after `~` must be a string:

```
LINE_COMMENT: "//" ~"\n";
```

### Shortcuts

`[:name:]` expands to a predefined regex:

- `line_comment` - `//` up to the end of line
- `block_comment` - `/* ... */`
- `ident` - `[a-zA-Z_][a-zA-Z0-9_]*`
- `integer` - `[0-9]+`
- `decimal` - `[0-9]+(\.[0-9]+)?`
- `string` - a double quoted string with escape sequences
- `char` - a single quoted character with escape sequences

```
token{
  COMMENT: [:line_comment:];
  ID: [:ident:];
}
```

### Rule calls and parameters

Rules can be called with arguments and declared with parameters:

```
call: expr(a, b);
expr(Tok a, Tok b): ...;
```

Call arguments are identifiers. Parameters are parsed but the argument binding is not
fully implemented in the code generators; calls are mainly used by the internal
left-recursion transformation.

## Start rule

```
%start: expr;
```

Required by `-lr1`, `-lalr1` and `-ielr`. Optional for `-lldfa`, where any generated
rule method can be the entry point.

## Precedence and associativity

Precedence comes from alternation order: the alternative declared first has the highest
precedence.

```
E: E "^" E | E ("*" | "/") E | E ("+" | "-") E | NUM;
```

Here `^` binds tighter than `*`/`/`, which bind tighter than `+`/`-`.

Use `%left` / `%right` at the end of a sequence to set associativity:

```
E: E "+" E %left | E "^" E %right | NUM;
```

Without a directive, left associativity is assumed when a conflict has to be resolved.

## Validation

The grammar is checked before generation, and these are reported as errors:

- undefined rule/token references
- duplicate token or rule names
- ambiguous token references (the same name declared in several modes)
- recursive token references
- unknown modes
- string literals in rules without a matching token
- `EOF` used as a token or rule name

The LL backend additionally reports ambiguities it detects while building decision
automata, as warnings: alternatives that can all match the same token, and greedy loops
(`a*`, `a+`) that may consume tokens meant for the next element. Bounded LL(k) lookahead
(default `k=4`, configurable with `-llk <k>`) resolves simple alternative choices and
direct greedy loops when the needed lookahead sets are disjoint; unresolved loops keep
runtime rollback unless `-llk 1` disables the optimization.

## Example

```
token{
  PLUS: "+";
  NUM: [0-9]+;
  WS: [ \t\r\n]+ -> skip;
}

%start: E;
E: E "+" E %left | NUM;
```
