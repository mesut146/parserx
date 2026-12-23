package mesut.parserx.gen.ast;

import mesut.parserx.gen.AstInfo;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.Options;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.Debug;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;

public class JavaAst extends AbstractAstEmitter {
    public Tree tree;
    CodeWriter w = new CodeWriter(true);
    Options options;
    Printer p;

    public JavaAst(Tree tree) {
        super(tree);
        this.tree = tree;
        this.options = tree.options;
        p = new Printer(w, options);
    }

    public void genAst() throws IOException {
        emit();
    }

    @Override
    protected void start() {
        if (options.packageName != null) {
            w.append("package %s;", options.packageName);
            w.append("");
        }
        w.append("import java.util.List;");
        w.append("import java.util.ArrayList;");
        w.append("");

        w.append("public class %s{", options.astClass);
        printTokenHelper();
        var base = AstGen.astNodeClass(tree);
        w.append("public static class %s{", base);
        w.append("public %s parent;", base);
        w.append("}");
    }

    @Override
    protected void end() {
        w.append("}");
        try {
            Utils.write(w.get(), new File(options.outDir, options.astClass + ".java"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    void printTokenHelper() {
        if (!Debug.printTokenQuote) return;
        w.append("");
        w.append("static void printToken(%s token, StringBuilder sb){", options.tokenClass);
        w.append("sb.append(\"'\").append(token.formatValue()).append(\"'\");");
        w.append("}");
        w.append("");
    }

    @Override
    protected void ruleStart(RuleDecl decl) {
        w.append("public static class %s extends %s{", decl.retType.name, AstGen.astNodeClass(tree));
    }

    @Override
    protected void ruleFieldsEnd(RuleDecl decl) {
        p.writePrinter(curRule, decl.rhs, false);
    }

    @Override
    protected void altStart(RuleDecl decl, Node alt) {
        w.append("public static class %s extends %s{", alt.astInfo.altType.name, AstGen.astNodeClass(tree));
        //holder ref
        w.append("%s holder;", curRule);
    }

    @Override
    protected void altEnd(RuleDecl decl, Node alt) {
        p.writePrinter(curRule, alt, true);
        w.append("}");
    }

    @Override
    protected void ruleEnd(RuleDecl decl) {
        w.append("}");
    }

    @Override
    protected void field(AstInfo info) {
        w.append("public %s %s;", info.nodeType, info.varName);
    }

    @Override
    protected void listField(AstInfo info) {
        w.append("public List<%s> %s = new ArrayList<>();", info.nodeType, info.varName);
    }

    @Override
    protected void whichField() {
        w.append("public int which;");
    }

    @Override
    protected void altField(AstInfo info) {
        w.append("%s %s;", info.altType.name, info.varName);
    }

    class Printer extends AstPrinterBase {
        Printer(CodeWriter w, Options options) {
            super(w, options);
        }

        @Override
        protected void beginMethod(boolean isAlt, Node rhs) {
            w.append("public String toString(){");
            if (isAlt) {
                w.append("StringBuilder sb = new StringBuilder();");
            } else {
                if (rhs.isOr()) {
                    w.append("StringBuilder sb = new StringBuilder(\"%s#\" + which + \"{\");", ruleName);
                } else {
                    w.append("StringBuilder sb = new StringBuilder(\"%s{\");", ruleName);
                }
            }
        }

        @Override
        protected void endMethod(boolean isAlt) {
            if (isAlt) {
                w.append("return sb.toString();");
            } else {
                w.append("return sb.append(\"}\").toString();");
            }
            w.append("}");
        }

        @Override
        protected void printToken(String expr) {
            if (Debug.printTokenQuote) {
                w.append("printToken(%s, sb);", expr);
            } else {
                w.append("sb.append(%s.value);", expr);
            }
        }

        @Override
        protected void printRule(String expr) {
            w.append("sb.append(%s.toString());", expr);
        }

        @Override
        protected void printAltField(Node alt) {
            w.append("sb.append(%s);", alt.astInfo.varName);
        }

        @Override
        protected void beginSequence() {
            w.append("boolean first = true;");
        }

        @Override
        protected void writeSeparatorCheck() {
            w.append("if(!first){");
            w.append("sb.append(\"%s\");", options.sequenceDelimiter);
            w.append("}");
        }

        @Override
        protected String optionalCondition(String v) {
            return v + " != null";
        }

        @Override
        protected String listCondition(String v) {
            return "!" + v + ".isEmpty()";
        }

        @Override
        protected String listAccess(String v) {
            return v + ".get(i)";
        }

        @Override
        protected void writeListBegin() {
            w.append("sb.append('[');");
        }

        @Override
        protected void writeListEnd() {
            w.append("sb.append(']');");
        }

        @Override
        protected void writeListSeparator(String v) {
            w.append("if(i < %s.size() - 1) sb.append(\"%s\");", v, options.arrayDelimiter);
        }

        @Override
        protected void writeFirstFalse() {
            w.append("first = false;");
        }
    }
}
