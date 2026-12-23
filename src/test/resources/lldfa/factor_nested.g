include "../common.g"

//same rule symbol repeated in alternatives must be expanded as a factor
E: A x | A y;
A: a b | a c;

//factor expansion through multiple rule levels
F: G x | G y;
G: H z;
H: a b | a c;
