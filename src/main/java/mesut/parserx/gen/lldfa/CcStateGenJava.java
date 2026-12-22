package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.*;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lr.IdMap;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;

import static mesut.parserx.gen.lexer.LexerGenerator.makeOctal;

public class CcStateGenJava {
    static final int INVALID_STATE = -1;
    Tree tree;
    Options options;
    CodeWriter w = new CodeWriter(true);
    LLDfaBuilder builder;
    //rule name -> index
    HashMap<Name, Integer> indexMap = new HashMap<>();
    IdMap idMap;
    LlTable table;

    public CcStateGenJava(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
    }

    public void gen() throws IOException {
        new RecursionHandler(tree).handleAll();
        ItemSet.forceClosure = false;
        builder = new LLDfaBuilder(tree);
        builder.factor();
        ParserUtils.genTokenType(tree);
        ParserGen.writeTS(options);
        idMap = LexerGenerator.gen(tree, Lang.JAVA).idMap;
        table = LlTable.build(tree, builder, idMap);
        int ruleIndex = 0;
        for (var rule : builder.rules.keySet()) {
            indexMap.put(rule, ruleIndex++);
        }

        header();
        writeUnpack();
        writeDecider();
        for (var entry : builder.rules.entrySet()) {
            var rule = entry.getKey();

            var decl = tree.getRule(rule);
            w.append("public %s %s throws IOException{", decl.retType, ParserGen.ruleHeader(decl));
            w.append("%s res = new %s();", decl.retType, decl.retType);

            var rhs = decl.rhs.asOr();
            w.append("switch(decide(%s)){", indexMap.get(rule));
            for (int i = 1; i <= rhs.size(); i++) {
                var ch = rhs.get(i - 1);
                w.append("case %d:{", i);
                var n = new RecursiveDescentWriter(w, tree);
                n.curRule = decl;
                n.writeAlt(ch);
                w.append("break;");
                w.append("}");
            }
            w.append("}");//switch
            w.append("return res;");
            w.append("}");
        }
        ParserGen.writeRest(tree, builder, w);

        w.append("}");
        var file = new File(options.outDir, options.parserClass + ".java");
        Utils.write(w.get(), file);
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
        return table.javaPacked(LexerGenerator::makeOctal);
    }

}
