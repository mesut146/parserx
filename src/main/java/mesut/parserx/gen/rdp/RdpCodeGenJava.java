package mesut.parserx.gen.rdp;

import mesut.parserx.gen.*;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lldfa.ParserGen;
import mesut.parserx.gen.lldfa.RecursionHandler;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;

//ordered-choice backtracking recursive descent java parser generator
public class RdpCodeGenJava {
    Tree tree;
    Options options;
    CodeWriter w = new CodeWriter(true);
    IdMap idMap;

    public RdpCodeGenJava(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
    }

    public void gen() throws IOException {
        new RecursionHandler(tree).handleAll();
        ParserUtils.genTokenType(tree);
        ParserGen.writeTS(options);
        idMap = LexerGenerator.gen(tree, Lang.JAVA).idMap;

        header();
        for (var decl : tree.rules) {
            ruleMethod(decl);
        }
        w.append("}");
        Utils.write(w.get(), new File(options.outDir, options.parserClass + ".java"));
    }

    void header() {
        if (options.packageName != null) {
            w.append("package %s;", options.packageName);
            w.append("");
        }
        w.append("import java.util.List;");
        w.append("import java.util.ArrayList;");
        w.append("import java.io.IOException;");
        w.append("");
        w.append("public class %s {", options.parserClass);
        w.append("TokenStream ts;");
        w.append("");
        w.append("public %s(%s lexer) throws IOException {", options.parserClass, options.lexerClass);
        w.append("this.ts = new TokenStream(lexer);");
        w.append("}");
        w.append("");
        w.append("public static class ParseFailure extends RuntimeException {");
        w.append("public ParseFailure(String message) {");
        w.append("super(message);");
        w.append("}");
        w.append("}");
        w.append("int farthestPos = -1;");
        w.append("String farthestMsg = null;");
        w.append("");
        w.append("ParseFailure fail(String message) {");
        w.append("int pos = ts.position();");
        w.append("if (pos >= farthestPos) {");
        w.append("farthestPos = pos;");
        w.append("farthestMsg = message;");
        w.append("}");
        w.append("return new ParseFailure(message);");
        w.append("}");
        w.append("");
        w.append("ParseFailure reportFailure(String fallback) {");
        w.append("if (farthestPos >= 0) return new ParseFailure(farthestMsg + \" at \" + farthestPos);");
        w.append("return new ParseFailure(fallback);");
        w.append("}");
        w.append("");
        w.append("%s expect(int type, String name) throws IOException {", options.tokenClass);
        w.append("if (ts.la.type != type) throw fail(\"unexpected token: \" + ts.la + \" expecting: \" + name);");
        w.append("return ts.consume(type, name);");
        w.append("}");
        w.append("");
    }

    void ruleMethod(RuleDecl decl) {
        w.append("public %s %s throws IOException {", decl.retType, ParserGen.ruleHeader(decl));
        if (decl.recInfo != null && (decl.recInfo.isState || decl.recInfo.isRec)) {
            w.append("%s res = null;", decl.retType);
        } else {
            w.append("%s res = new %s();", decl.retType, decl.retType);
        }
        var writer = new RdpWriterJava(w, tree);
        writer.writeRuleBody(decl);
        w.append("return res;");
        w.append("}");
        w.append("");
    }
}
