package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.*;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.IdMap;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;

import static mesut.parserx.gen.CodeUtils.makeOctal;

public class LlCodeGenJava {
    Tree tree;
    Options options;
    CodeWriter w = new CodeWriter(true);
    LLDfaBuilder builder;
    //rule name -> index
    HashMap<Name, Integer> indexMap = new HashMap<>();
    IdMap idMap;
    LlTable table;
    LlKLookahead llk;
    HashMap<Name, LlKLookahead.RuleChoice> llkChoices = new HashMap<>();

    public LlCodeGenJava(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
    }

    public void gen() throws IOException {
        new RecursionHandler(tree).handleAll();
        LlItemSet.forceClosure = false;
        builder = new LLDfaBuilder(tree);
        builder.prepare();
        if (options.maxLookahead > 1) {
            llk = new LlKLookahead(tree, options.maxLookahead);
            if (llk.usable()) builder.llk = llk;
            else llk = null;
        }
        builder.factor();
        ParserUtils.genTokenType(tree);
        ParserGen.writeTS(options);
        idMap = LexerGenerator.gen(tree, Lang.JAVA).idMap;
        table = LlTable.build(tree, builder, idMap);
        indexMap = ParserGen.indexRules(builder);
        computeLlkChoices();

        header();
        writeUnpack();
        writeDecider();
        for (var entry : builder.rules.entrySet()) {
            var rule = entry.getKey();

            var decl = tree.getRule(rule);
            w.append("public %s %s throws IOException{", decl.retType, ParserGen.ruleHeader(decl));
            w.append("%s res = new %s();", decl.retType, decl.retType);

            var rhs = decl.rhs.asOr();
            var choice = llkChoices.get(rule);
            if (choice != null) {
                var condWriter = new RecursiveDescentWriter(w, tree, llk);
                condWriter.curRule = decl;
                w.append("int llkAlt = 0;");
                boolean lastFallback = LlKLookahead.hasEofPadding(choice.alternatives.get(choice.alternatives.size() - 1));
                for (int i = 0; i < choice.alternatives.size(); i++) {
                    if (i == choice.alternatives.size() - 1 && lastFallback) {
                        w.append("%sllkAlt = %d;", i == 0 ? "" : "else ", i + 1);
                    } else {
                        w.append("%sif (%s) llkAlt = %d;", i == 0 ? "" : "else ",
                                condWriter.matchSequences(choice.alternatives.get(i)), i + 1);
                    }
                }
                w.append("switch(llkAlt){");
            } else {
                w.append("switch(decide(%s)){", indexMap.get(rule));
            }
            for (int i = 1; i <= rhs.size(); i++) {
                var ch = rhs.get(i - 1);
                w.append("case %d:{", i);
                var n = new RecursiveDescentWriter(w, tree, llk);
                n.curRule = decl;
                n.writeAlt(ch);
                w.append("break;");
                w.append("}");
            }
            w.append("}");//switch
            w.append("return res;");
            w.append("}");
        }
        ParserGen.writeNonDfaRules(tree, builder, w, llk);

        w.append("}");
        var file = new File(options.outDir, options.parserClass + ".java");
        Utils.write(w.get(), file);
    }

    void computeLlkChoices() {
        llkChoices.clear();
        if (llk == null) return;
        for (var rule : builder.rules.keySet()) {
            var decl = tree.getRule(rule);
            if (decl == null || decl.recInfo != null || !decl.parameterList.isEmpty()) continue;
            var choice = llk.ruleChoice(decl);
            if (choice != null) llkChoices.put(decl.ref, choice);
        }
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
        w.append("public class %s{", options.parserClass);

        w.append("TokenStream ts;", options.lexerClass);
        w.append("static String trans_packed = %s;", getPacked());
        //w.append("static int[][][] trans = %s;", genTrans());
        w.append("static int[][][] trans;");
        w.append("");

        w.append("public %s(%s lexer) throws IOException{", options.parserClass, options.lexerClass);
        w.all("this.ts = new TokenStream(lexer);\n}");
        w.append("");
    }

    void writeUnpack() {
        w.append("static{");
        w.append("int pos = 0;");
        w.append("int ruleCount = trans_packed.charAt(pos++);");
        w.append("int tokenCount = trans_packed.charAt(pos++);");
        w.append("trans = new int[ruleCount][][];");

        w.append("for(int rule = 0;rule < ruleCount;rule++){");
        w.append("int maxState = trans_packed.charAt(pos++);");
        w.append("int[][] arr = new int[maxState + 1][tokenCount];");
        w.append("trans[rule] = arr;");
        w.append("for(int state = 1;state <= maxState;state++){");
        w.append("int trCount = trans_packed.charAt(pos++);");
        w.append("for(int tr = 0;tr < trCount;tr++){");
        w.append("int token = trans_packed.charAt(pos++);");
        w.append("int action = trans_packed.charAt(pos++);");
        w.append("arr[state][token] = action;");
        w.append("}");//tr
        w.append("}");//state
        w.append("}");//rule
        w.append("}");
    }

    void writeDecider() {
        //last 6 bit is alt number max: 2^6-1=63
        //first 25 bit is target state max: 67million
        w.append("public int decide(int ruleIndex) throws IOException{");
        w.append("int[][] map = trans[ruleIndex];");
        w.append("int alt = 0;");
        w.append("int state = 1;");
        w.append("while(true){");
        w.append("int act = map[state][ts.la.type];");
        w.append("if(act == 0){");
        w.append("ts.pop();");
        w.append("break;");
        w.append("}");
        w.append("int tmpAlt = act & ((1 << 6) - 1);");
        w.append("alt = tmpAlt == 0 ? alt : tmpAlt;");
        w.append("state = act >>> 6;");
        w.append("ts.pop();");
        w.append("}");
        w.append("if(alt == 0) throw new RuntimeException(\"parse error: no alt\");");
        w.append("ts.unmark();");
        w.append("return alt;");
        w.all("}\n");
    }

    String getPacked() {
        return table.javaPacked(CodeUtils::makeOctal);
    }

}
