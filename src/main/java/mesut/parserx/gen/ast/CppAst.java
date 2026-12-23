package mesut.parserx.gen.ast;

import mesut.parserx.gen.AstInfo;
import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.Options;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;

public class CppAst extends AbstractAstEmitter {
    public Tree tree;
    CodeWriter astWriter = new CodeWriter(true);
    Options options;
    CodeWriter sourceWriter = new CodeWriter(true);

    public CppAst(Tree tree) {
        super(tree);
        this.tree = tree;
        this.options = tree.options;
    }

    public void genAst() throws IOException {
        emit();
    }

    @Override
    protected void start() {
        astWriter.append("#pragma once");
        astWriter.append("");
        astWriter.append("#include <vector>");
        astWriter.append("#include <string>");
        astWriter.append("#include <sstream>");
        astWriter.append("#include \"%s.h\"", options.tokenClass);
        astWriter.append("");
        options.openNamespace(astWriter);

        astWriter.append("class %s{", options.astClass);
        astWriter.append("public:");
        var base = AstGen.astNodeClass(tree);
        astWriter.append("class %s{", base);
        astWriter.append("public:");
        astWriter.append("%s* parent = nullptr;", base);
        astWriter.down();
        astWriter.append("};");
        astWriter.append("");
        //forwards
        for (RuleDecl decl : tree.rules) {
            astWriter.append("class %s;", decl.retType.name);
        }
        astWriter.append("");
    }

    @Override
    protected void end() {
        astWriter.down();
        astWriter.append("};");
        options.closeNamespace(astWriter);
        try {
            Utils.write(astWriter.get(), new File(options.outDir, options.astClass + ".h"));
            source();
            Utils.write(sourceWriter.get(), new File(options.outDir, options.astClass + ".cpp"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    void source() {
        sourceWriter.append("#include \"%s.h\"", options.astClass);
        sourceWriter.append("");
        options.openNamespace(sourceWriter);
        var printer = new CppPrinter(sourceWriter, options);
        for (RuleDecl decl : tree.rules) {
            curDecl = decl;
            curRule = decl.baseName();
            sourceWriter.append("%s::%s::%s() = default;", options.astClass, decl.retType.name, decl.retType.name);
            printer.writePrinter(decl.retType.name, null, decl.rhs, false);

            if (decl.rhs.isOr()) {
                for (Node ch : decl.rhs.asOr()) {
                    if (ch.isEpsilon()) continue;
                    String alt = ch.astInfo.altType.name;
                    sourceWriter.append("%s::%s::%s::%s() = default;", options.astClass, decl.retType.name, alt, alt);
                    printer.writePrinter(decl.retType.name, alt, ch, true);
                }
            }
        }
        options.closeNamespace(sourceWriter);
    }

    @Override
    protected void ruleStart(RuleDecl decl) {
        astWriter.append("class %s : public %s{", decl.retType.name, AstGen.astNodeClass(tree));
        astWriter.append("public:");
        astWriter.append("%s();", decl.retType.name);//ctor
        if (decl.rhs.isOr()) {
            //forward alts
            for (Node ch : decl.rhs.asOr()) {
                if (ch.isEpsilon()) continue;
                astWriter.append("class %s;", ch.astInfo.altType.name);
            }
            astWriter.append("");
        }
    }

    @Override
    protected void ruleFieldsEnd(RuleDecl decl) {
        //fields are emitted by the shared model visitor, toString is declared at ruleEnd
    }

    @Override
    protected void altStart(RuleDecl decl, Node alt) {
        String typeName = alt.astInfo.altType.name;
        astWriter.append("class %s : public %s{", typeName, AstGen.astNodeClass(tree));
        astWriter.append("public:");
        astWriter.append("%s();", typeName);
        astWriter.append("%s* holder;", new AstType(options.astClass, curRule).cpp());
    }

    @Override
    protected void altEnd(RuleDecl decl, Node alt) {
        astWriter.append("std::string toString();");
        astWriter.down();
        astWriter.append("};");
    }

    @Override
    protected void ruleEnd(RuleDecl decl) {
        astWriter.append("std::string toString();");
        astWriter.down();
        astWriter.append("};");
    }

    @Override
    protected void field(AstInfo info) {
        astWriter.append("%s* %s;", info.nodeType.cpp(), info.varName);
    }

    @Override
    protected void listField(AstInfo info) {
        astWriter.append("std::vector<%s*> %s;", info.nodeType.cpp(), info.varName);
    }

    @Override
    protected void whichField() {
        astWriter.append("int which;");
    }

    @Override
    protected void altField(AstInfo info) {
        astWriter.append("%s* %s;", info.altType.name, info.varName);
    }

    class CppPrinter extends AstPrinterBase {
        CppPrinter(CodeWriter w, Options options) {
            super(w, options);
        }

        @Override
        protected void beginMethod(boolean isAlt, Node rhs) {
            if (isAlt) {
                w.append("std::string %s::%s::%s::toString(){", options.astClass, ruleName, altName);
                w.append("std::stringstream sb;");
            } else {
                w.append("std::string %s::%s::toString(){", options.astClass, ruleName);
                w.append("std::stringstream sb;");
                if (rhs.isOr()) {
                    w.append("sb << \"%s#\" << which << \"{\";", ruleName);
                } else {
                    w.append("sb << \"%s{\";", ruleName);
                }
            }
        }

        @Override
        protected void endMethod(boolean isAlt) {
            if (!isAlt) {
                w.append("sb << \"}\";");
            }
            w.append("return sb.str();");
            w.append("}");
        }

        @Override
        protected void printToken(String expr) {
            w.append("sb << \"'\" << %s->value << \"'\";", expr);
        }

        @Override
        protected void printRule(String expr) {
            w.append("sb << %s->toString();", expr);
        }

        @Override
        protected void printAltField(Node alt) {
            w.append("sb << %s->toString();", alt.astInfo.varName);
        }

        @Override
        protected void beginSequence() {
            w.append("bool first = true;");
        }

        @Override
        protected void writeSeparatorCheck() {
            w.append("if(!first) sb << \"%s\";", options.sequenceDelimiter);
        }

        @Override
        protected String optionalCondition(String v) {
            return v + " != nullptr";
        }

        @Override
        protected String listCondition(String v) {
            return "!" + v + ".empty()";
        }

        @Override
        protected String listAccess(String v) {
            return v + ".at(i)";
        }

        @Override
        protected void writeListBegin() {
            w.append("sb << \"[\";");
        }

        @Override
        protected void writeListEnd() {
            w.append("sb << \"]\";");
        }

        @Override
        protected void writeListSeparator(String v) {
            w.append("if(i < %s.size() - 1) sb << \"%s\";", v, options.arrayDelimiter);
        }

        @Override
        protected void writeFirstFalse() {
            w.append("first = false;");
        }
    }
}
