package mesut.parserx.gen.rdp;

import mesut.parserx.gen.*;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lldfa.ParserGen;
import mesut.parserx.gen.lldfa.RecursionHandler;
import mesut.parserx.nodes.*;
import java.util.Set;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;

//ordered-choice backtracking recursive descent java parser generator
public class RdpCodeGenJava {
    Tree tree;
    Options options;
    CodeWriter w = new CodeWriter(true);
    IdMap idMap;
    boolean hasMemo;
    java.util.Map<mesut.parserx.nodes.Name, java.util.Set<mesut.parserx.nodes.Name>> follow;

    //rules with parameters, recursion-control or side-effecting nodes cannot be memoized safely
    boolean canMemo(RuleDecl decl) {
        if (!decl.parameterList.isEmpty() || decl.recInfo != null) return false;
        return !hasSpecial(decl.rhs);
    }

    static boolean hasSpecial(Node node) {
        var found = new boolean[]{false};
        node.accept(new BaseVisitor<Void, Void>() {
            @Override
            public Void visitName(Name name, Void arg) {
                if (name.action != null || !name.args2.isEmpty()) found[0] = true;
                return null;
            }

            @Override
            public Void visitFactored(Factored factored, Void arg) {
                found[0] = true;
                return null;
            }
        }, null);
        return found[0];
    }

    public RdpCodeGenJava(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
    }

    public void gen() throws IOException {
        new RecursionHandler(tree).handleAll();
        follow = RdpFollowSet.compute(tree);
        ParserUtils.genTokenType(tree);
        ParserGen.writeTS(options);
        idMap = LexerGenerator.gen(tree, Lang.JAVA).idMap;

        hasMemo = false;
        for (var decl : tree.rules) {
            if (canMemo(decl)) hasMemo = true;
        }
        header();
        int ruleId = 0;
        for (var decl : tree.rules) {
            ruleMethod(decl, ruleId++);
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
        if (hasMemo) {
            w.append("static class Memo {");
            w.append("%s ok; int end; Object node; String message;", "boolean");
            w.append("Memo(boolean ok, int end, Object node, String message) { this.ok = ok; this.end = end; this.node = node; this.message = message; }");
            w.append("}");
            w.append("java.util.HashMap<Long, Memo> memo = new java.util.HashMap<>();");
            w.append("");
        }
    }

    void ruleMethod(RuleDecl decl, int ruleId) {
        var memo = canMemo(decl);
        w.append("public %s %s throws IOException {", decl.retType, ParserGen.ruleHeader(decl));
        if (memo) {
            w.append("int memoPos = ts.position();");
            w.append("long memoKey = %dL * 4294967296L + (memoPos & 0xffffffffL);", ruleId);
            w.append("Memo memoEntry = memo.get(memoKey);");
            w.append("if (memoEntry != null) {");
            w.append("if (memoEntry.ok) {");
            w.append("ts.reset(memoEntry.end);");
            w.append("return (%s) memoEntry.node;", decl.retType);
            w.append("}");
            w.append("throw new ParseFailure(memoEntry.message);");
            w.append("}");
        }
        if (decl.recInfo != null && (decl.recInfo.isState || decl.recInfo.isRec)) {
            w.append("%s res = null;", decl.retType);
        } else {
            w.append("%s res = new %s();", decl.retType, decl.retType);
        }
        if (memo) {
            w.append("try {");
        }
        var writer = new RdpWriterJava(w, tree, follow);
        writer.writeRuleBody(decl);
        if (memo) {
            w.append("memo.put(memoKey, new Memo(true, ts.mark(), res, null));");
            w.append("} catch (ParseFailure memoEx) {");
            w.append("memo.put(memoKey, new Memo(false, 0, null, memoEx.getMessage()));");
            w.append("throw memoEx;");
            w.append("}");
        }
        w.append("return res;");
        w.append("}");
        w.append("");
    }
}
