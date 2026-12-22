package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.*;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lr.IdMap;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

//c++ recursive descent parser generator
public class CcStateGenCpp {
    public static final String TOKEN_STREAM = "TokenStream";
    Tree tree;
    Options options;
    CodeWriter h = new CodeWriter(true);
    CodeWriter cpp = new CodeWriter(true);
    LLDfaBuilder builder;
    //rule name -> index
    HashMap<Name, Integer> indexMap = new HashMap<>();
    IdMap idMap;
    String parserClass;

    public CcStateGenCpp(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
        this.parserClass = options.parserClass;
    }

    public void gen() throws IOException {
        new RecursionHandler(tree).handleAll();
        ItemSet.forceClosure = false;
        builder = new LLDfaBuilder(tree);
        builder.factor();
        int index = 0;
        for (var rule : builder.rules.keySet()) {
            indexMap.put(rule, index++);
        }
        idMap = LexerGenerator.gen(tree, Lang.CPP).idMap;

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
        if (options.namespace != null) {
            h.append("}");
        }
        if (options.namespace != null) {
            cpp.append("}");
        }
        Utils.write(h.get(), new File(options.outDir, parserClass + ".h"));
        Utils.write(cpp.get(), new File(options.outDir, parserClass + ".cpp"));
    }

    void writeTokens() throws IOException {
        var w = new CodeWriter(true);
        w.append("#pragma once");
        w.append("");
        if (options.namespace != null) {
            w.append("namespace %s {", options.namespace);
        }
        w.append("namespace Tokens {");
        for (int id = 0; id <= idMap.lastTokenId; id++) {
            var name = idMap.getName(id);
            var tokenName = id == 0 ? "EOF_" : name.name;
            w.append("constexpr int %s = %d;", tokenName, id);
        }
        w.append("}");
        if (options.namespace != null) {
            w.append("}");
        }
        Utils.write(w.get(), new File(options.outDir, "Tokens.h"));
    }

    void writeTokenStream() throws IOException {
        var temp = new Template("token_stream.h.template");
        temp.set("lexer_class", options.lexerClass);
        temp.set("lexer_function", options.lexerFunction);
        temp.set("token_class", options.tokenClass);
        temp.set("token_stream_class", TOKEN_STREAM);
        temp.set("namespace_begin", options.namespace == null ? "" : "namespace " + options.namespace + " {");
        temp.set("namespace_end", options.namespace == null ? "" : "}");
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
        if (options.namespace != null) {
            h.append("namespace %s {", options.namespace);
        }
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
        var sb = new StringBuilder();
        sb.append(decl.ref.name);
        sb.append("(");
        for (int i = 0; i < decl.parameterList.size(); i++) {
            if (i > 0) sb.append(", ");
            var param = decl.parameterList.get(i);
            if (param.type != null) {
                sb.append(param.type.cpp()).append("* ");
            }
            sb.append(param.name);
        }
        sb.append(")");
        return sb.toString();
    }

    void writeTable() {
        var data = new ArrayList<Integer>();
        data.add(builder.rules.size());
        //token count
        data.add(idMap.lastTokenId + 1);
        for (var entry : builder.rules.entrySet()) {
            //shrink state ids to have less space
            var stateIdMap = new HashMap<Integer, Integer>();
            int id = 0;
            for (var state : entry.getValue()) {
                stateIdMap.put(state.stateId, ++id);
            }
            data.add(id);//max state

            var sorted = entry.getValue().stream()
                    .sorted(Comparator.comparingInt(s -> stateIdMap.get(s.stateId)))
                    .collect(Collectors.toList());

            for (var state : sorted) {
                data.add(getTrCount(state));
                for (var tr : state.transitions) {
                    Set<Name> firstSet;
                    if (!tr.symbol.asName().isToken) {
                        firstSet = FirstSet.tokens(tr.symbol, tree);
                    } else {
                        firstSet = new HashSet<>();
                        firstSet.add(tr.symbol.asName());
                    }
                    for (var token : firstSet) {
                        data.add(idMap.getId(token));
                        int target = stateIdMap.get(tr.target.stateId);
                        int alt = tr.target.which.orElse(0);
                        data.add(alt | (target << 6));
                    }
                }
            }
        }

        cpp.append("#include \"%s.h\"", parserClass);
        cpp.append("#include <stdexcept>");
        cpp.append("");
        if (options.namespace != null) {
            cpp.append("namespace %s {", options.namespace);
        }
        cpp.append("static const int trans_data[] = {%s};", join(data));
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

    String join(List<Integer> data) {
        var sb = new StringBuilder();
        for (int i = 0; i < data.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(data.get(i));
            if (i % 20 == 19 && i < data.size() - 1) sb.append("\n");
        }
        return sb.toString();
    }

    int getTrCount(ItemSet set) {
        var cnt = 0;
        for (var tr : set.transitions) {
            if (tr.symbol.asName().isToken) {
                cnt++;
            } else {
                cnt += FirstSet.tokens(tr.symbol, tree).size();
            }
        }
        return cnt;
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
            cpp.append("switch (decide(%d)) {", indexMap.get(decl.ref));
            var rhs = decl.rhs.asOr();
            for (int i = 1; i <= rhs.size(); i++) {
                cpp.append("case %d: {", i);
                var n = new NormalWriterCpp(cpp, tree);
                n.curRule = decl;
                rhs.get(i - 1).accept(n, null);
                cpp.append("break;");
                cpp.append("}");
            }
            cpp.append("}");
        } else {
            var n = new NormalWriterCpp(cpp, tree);
            n.curRule = decl;
            decl.rhs.accept(n, null);
        }
        cpp.append("return res;");
        cpp.append("}");
        cpp.append("");
    }
}
