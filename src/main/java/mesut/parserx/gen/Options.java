package mesut.parserx.gen;

public class Options {
    public String parserClass = "Parser";
    public String lexerClass = "Lexer";
    public String lexerFunction = "next";
    public String tokenClass = "Token";
    public String packageName;
    //c++ namespace for generated code
    public String namespace;
    public String outDir;
    public String astClass = "Ast";
    public String nodeSuffix = "";

    public String sequenceDelimiter = ", ";
    public String arrayDelimiter = ", ";
    public boolean dump = false;
    //fail on grammar ambiguities instead of warning
    public boolean strict = false;
    //minimize generated lexer dfa
    public boolean minimize = true;
    //maximum lookahead for LL(k) decisions/loops (1 disables LL(k) optimization)
    public int maxLookahead = 4;

    public boolean hasNamespace() {
        return namespace != null && !namespace.isEmpty();
    }

    public String namespaceBegin() {
        return hasNamespace() ? "namespace " + namespace + " {" : "";
    }

    public String namespaceEnd() {
        return hasNamespace() ? "}" : "";
    }

    //open/close a c++ namespace in generated code if configured
    public void openNamespace(CodeWriter w) {
        if (hasNamespace()) w.append("namespace %s {", namespace);
    }

    public void closeNamespace(CodeWriter w) {
        if (hasNamespace()) w.append("}");
    }
}
