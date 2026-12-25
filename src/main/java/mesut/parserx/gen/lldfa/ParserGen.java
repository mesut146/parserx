package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.Lang;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.Template;
import mesut.parserx.gen.ast.AstGen;
import mesut.parserx.gen.transform.GreedyNormalizer;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;

public class ParserGen {

    public static void genLl(Tree tree, Lang target) throws IOException {
        tree.prepare();
        //LexerGenerator.gen(tree, target);
        new GroupHoister(tree).normalize();
        AstGen.gen(tree, target);
        //normalize cross-rule greedy tails after AST shape is fixed; direct loops are
        //handled at runtime by the LL writer
        new GreedyNormalizer(tree, false).normalize();
        if (target == Lang.JAVA) {
            new LlCodeGenJava(tree).gen();
        } else if (target == Lang.CPP) {
            new LlCodeGenCpp(tree).gen();
        } else {
            throw new RuntimeException("not yet");
        }
    }

    public static void writeTS(Options options) throws IOException {
        File file = new File(options.outDir, "TokenStream.java");
        var temp = new Template("token_stream.java.template");
        if (options.packageName == null) {
            temp.set("package", "");
        } else {
            temp.set("package", "package " + options.packageName + ";");
        }
        temp.set("lexer_class", options.lexerClass);
        temp.set("lexer_function", options.lexerFunction);
        temp.set("token_class", options.tokenClass);
        Utils.write(temp.toString(), file);
    }

    public static void writeNonDfaRules(Tree tree, LLDfaBuilder builder, CodeWriter w) {
        writeNonDfaRules(tree, builder, w, null);
    }

    public static void writeNonDfaRules(Tree tree, LLDfaBuilder builder, CodeWriter w, LlKLookahead llk) {
        for (var decl : tree.rules) {
            if (builder.rules.containsKey(decl.ref)) continue;
            w.append("public %s %s throws IOException{", decl.retType, ruleHeader(decl));
            if (decl.recInfo != null && (decl.recInfo.isState || decl.recInfo.isRec)) {
                w.append("%s res = null;", decl.retType);
            } else {
                w.append("%s res = new %s();", decl.retType, decl.retType);
            }
            var nw = new RecursiveDescentWriter(w, tree, llk);
            nw.curRule = decl;
            decl.rhs.accept(nw, null);
            w.append("return res;");
            w.append("}");

        }
    }

    public static String ruleHeader(RuleDecl decl) {
        return ruleHeader(decl, false);
    }

    public static String ruleHeader(RuleDecl decl, boolean cpp) {
        StringBuilder sb = new StringBuilder();
        sb.append(decl.ref.name);
        sb.append("(");
        for (int i = 0; i < decl.parameterList.size(); i++) {
            if (i > 0) sb.append(", ");
            var param = decl.parameterList.get(i);
            if (cpp) {
                if (param.type != null) {
                    sb.append(param.type.cpp()).append("* ");
                }
                sb.append(param.name);
            } else {
                sb.append(param.toString());
            }
        }
        sb.append(")");
        return sb.toString();
    }

    public static HashMap<Name, Integer> indexRules(LLDfaBuilder builder) {
        var map = new HashMap<Name, Integer>();
        int index = 0;
        for (var rule : builder.rules.keySet()) {
            map.put(rule, index++);
        }
        return map;
    }
}
