include "../common.g"

//indirect left recursive rules whose primaries come through other recursive rules
A: A a | B b | x;
B: C c | y;
C: A d | z;
