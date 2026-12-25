package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.*;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.IdMap;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.*;

//c++ recursive descent parser generator
public class LlCodeGenCpp {
    public static final String TOKEN_STREAM = "TokenStream";
    Tree tree;
    Options options;
    CodeWriter h = new CodeWriter(true);
    CodeWriter cpp = new CodeWriter(true);
    LLDfaBuilder builder;
    //rule name -> index
    HashMap<Name, Integer> indexMap = new HashMap<>();
    IdMap idMap;
    LlTable table;
    String parserClass;
    LlKLookahead llk;
    HashMap<Name, LlKLookahead.RuleChoice> llkChoices = new HashMap<>();

    public LlCodeGenCpp(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
        this.parserClass = options.parserClass;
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
        indexMap = ParserGen.indexRules(builder);
        idMap = LexerGenerator.gen(tree, Lang.CPP).idMap;
        table = LlTable.build(tree, builder, idMap);
        computeLlkChoices();

        writeTokens();
        writeTokenStream();
        header();
        writeTable();
        writeDecider();
        for (var entry : builder.rules.entrySet()) {
            ruleMethod(tree.getRule(entry.getKey()), true);
        }
        for (var decl : tree.rules) {
            if (builder.rules.containsKey(decl.ref)) continue;
            ruleMethod(decl, false);
        }
        h.down();
        h.append("};");
        options.closeNamespace(h);
        options.closeNamespace(cpp);
        Utils.write(h.get(), new File(options.outDir, parserClass + ".h"));
        Utils.write(cpp.get(), new File(options.outDir, parserClass + ".cpp"));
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

    void writeTokens() throws IOException {
        var w = new CodeWriter(true);
        w.append("#pragma once");
        w.append("");
        options.openNamespace(w);
        w.append("namespace Tokens {");
        for (int id = 0; id <= idMap.lastTokenId; id++) {
            var name = idMap.getName(id);
            var tokenName = id == 0 ? "EOF_" : name.name;
            w.append("constexpr int %s = %d;", tokenName, id);
        }
        w.append("}");
        options.closeNamespace(w);
        Utils.write(w.get(), new File(options.outDir, "Tokens.h"));
    }

    void writeTokenStream() throws IOException {
        var temp = new Template("token_stream.h.template");
        temp.set("lexer_class", options.lexerClass);
        temp.set("lexer_function", options.lexerFunction);
        temp.set("token_class", options.tokenClass);
        temp.set("token_stream_class", TOKEN_STREAM);
        temp.set("namespace_begin", options.namespaceBegin());
        temp.set("namespace_end", options.namespaceEnd());
        Utils.write(temp.toString(), new File(options.outDir, TOKEN_STREAM + ".h"));
    }

    void header() {
        h.append("#pragma once");
        h.append("");
        h.append("#include <vector>");
        h.append("#include <string>");
        h.append("#include \"%s.h\"", options.lexerClass);
        h.append("#include \"%s.h\"", TOKEN_STREAM);
        h.append("#include \"Tokens.h\"");
        h.append("#include \"%s.h\"", options.astClass);
        h.append("");
        options.openNamespace(h);
        h.append("class %s {", parserClass);
        h.append("%s ts;", TOKEN_STREAM);
        h.append("static std::vector<std::vector<std::vector<int>>> trans;");
        h.append("");
        h.append("void initTrans();");
        h.append("");
        h.append("public:");
        h.append("%s(%s& lexer);", parserClass, options.lexerClass);
        h.append("int decide(int ruleIndex);");
        h.append("");
        for (var decl : tree.rules) {
            h.append("%s* %s;", decl.retType.cpp(), ruleHeader(decl));
        }
    }

    String ruleHeader(RuleDecl decl) {
        return ParserGen.ruleHeader(decl, true);
    }

    void writeTable() {
        var data = table.flatData();

        cpp.append("#include \"%s.h\"", parserClass);
        cpp.append("#include <stdexcept>");
        cpp.append("");
        options.openNamespace(cpp);
        cpp.append("static const int trans_data[] = {%s};", CodeUtils.joinInts(data, ", ", 20));
        cpp.append("");
        cpp.append("std::vector<std::vector<std::vector<int>>> %s::trans;", parserClass);
        cpp.append("");
        cpp.append("%s::%s(%s& lexer) : ts(lexer) {", parserClass, parserClass, options.lexerClass);
        cpp.append("if (trans.empty()) initTrans();");
        cpp.append("}");
        cpp.append("");
        cpp.append("void %s::initTrans() {", parserClass);
        cpp.append("int pos = 0;");
        cpp.append("int ruleCount = trans_data[pos++];");
        cpp.append("int tokenCount = trans_data[pos++];");
        cpp.append("trans.resize(ruleCount);");
        cpp.append("for (int rule = 0; rule < ruleCount; rule++) {");
        cpp.append("int maxState = trans_data[pos++];");
        cpp.append("auto& arr = trans[rule];");
        cpp.append("arr.assign(maxState + 1, std::vector<int>(tokenCount, 0));");
        cpp.append("for (int state = 1; state <= maxState; state++) {");
        cpp.append("int trCount = trans_data[pos++];");
        cpp.append("for (int tr = 0; tr < trCount; tr++) {");
        cpp.append("int token = trans_data[pos++];");
        cpp.append("int action = trans_data[pos++];");
        cpp.append("arr[state][token] = action;");
        cpp.append("}");
        cpp.append("}");
        cpp.append("}");
        cpp.append("}");
        cpp.append("");
    }

    void writeDecider() {
        cpp.append("int %s::decide(int ruleIndex) {", parserClass);
        cpp.append("auto& map = trans[ruleIndex];");
        cpp.append("int alt = 0;");
        cpp.append("int state = 1;");
        cpp.append("while (true) {");
        cpp.append("int act = map[state][ts.la->type];");
        cpp.append("if (act == 0) {");
        cpp.append("ts.pop();");
        cpp.append("break;");
        cpp.append("}");
        cpp.append("int tmpAlt = act & ((1 << 6) - 1);");
        cpp.append("alt = tmpAlt == 0 ? alt : tmpAlt;");
        cpp.append("state = act >> 6;");
        cpp.append("ts.pop();");
        cpp.append("}");
        cpp.append("if (alt == 0) throw std::runtime_error(\"parse error: no alt\");");
        cpp.append("ts.unmark();");
        cpp.append("return alt;");
        cpp.append("}");
        cpp.append("");
    }

    void ruleMethod(RuleDecl decl, boolean hasDfa) {
        var retType = decl.retType.cpp() + "*";
        cpp.append("%s %s::%s {", retType, parserClass, ruleHeader(decl));
        if (!hasDfa && decl.recInfo != null && (decl.recInfo.isState || decl.recInfo.isRec)) {
            cpp.append("%s res = nullptr;", retType);
        } else {
            cpp.append("%s res = new %s();", retType, decl.retType.cpp());
        }
        if (hasDfa) {
            var rhs = decl.rhs.asOr();
            var choice = llkChoices.get(decl.ref);
            if (choice != null) {
                var condWriter = new RecursiveDescentWriterCpp(cpp, tree, llk);
                condWriter.curRule = decl;
                cpp.append("int llkAlt = 0;");
                boolean lastFallback = LlKLookahead.hasEofPadding(choice.alternatives.get(choice.alternatives.size() - 1));
                for (int i = 0; i < choice.alternatives.size(); i++) {
                    if (i == choice.alternatives.size() - 1 && lastFallback) {
                        cpp.append("%sllkAlt = %d;", i == 0 ? "" : "else ", i + 1);
                    } else {
                        cpp.append("%sif (%s) llkAlt = %d;", i == 0 ? "" : "else ",
                                condWriter.matchSequences(choice.alternatives.get(i)), i + 1);
                    }
                }
                cpp.append("switch (llkAlt) {");
            } else {
                cpp.append("switch (decide(%d)) {", indexMap.get(decl.ref));
            }
            for (int i = 1; i <= rhs.size(); i++) {
                cpp.append("case %d: {", i);
                var n = new RecursiveDescentWriterCpp(cpp, tree, llk);
                n.curRule = decl;
                n.writeAlt(rhs.get(i - 1));
                cpp.append("break;");
                cpp.append("}");
            }
            cpp.append("}");
        } else {
            var n = new RecursiveDescentWriterCpp(cpp, tree, llk);
            n.curRule = decl;
            decl.rhs.accept(n, null);
        }
        cpp.append("return res;");
        cpp.append("}");
        cpp.append("");
    }
}
