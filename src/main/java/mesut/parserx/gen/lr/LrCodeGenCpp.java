package mesut.parserx.gen.lr;

import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.Lang;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

//c++ table driven lr parser generator
public class LrCodeGenCpp {
    LrDFAGen gen;
    Tree tree;
    Options options;
    IdMap idMap;
    TreeSet<RuleDecl> ruleSet = new TreeSet<>(Comparator.comparingInt(rd -> rd.index));
    CodeWriter h = new CodeWriter(true);
    CodeWriter cpp = new CodeWriter(true);

    public LrCodeGenCpp(LrDFAGen gen, Options options) {
        this.gen = gen;
        this.tree = gen.tree;
        this.options = options;
    }

    public void gen() throws IOException {
        idMap = LexerGenerator.gen(tree, Lang.CPP).idMap;
        for (var list : gen.treeInfo.ruleMap.values()) {
            ruleSet.addAll(list);
        }
        writeHeader();
        writeSource();
        Utils.write(h.get(), new File(options.outDir, options.parserClass + ".h"));
        Utils.write(cpp.get(), new File(options.outDir, options.parserClass + ".cpp"));
        writeNode();
        writeSymbols();
    }

    void writeHeader() {
        h.append("#pragma once");
        h.append("");
        h.append("#include <vector>");
        h.append("#include <stack>");
        h.append("#include <string>");
        h.append("#include \"%s.h\"", options.lexerClass);
        h.append("#include \"Node.h\"");
        h.append("");
        if (options.namespace != null) {
            h.append("namespace %s {", options.namespace);
        }
        h.append("class %s {", options.parserClass);
        h.append("%s& lexer;", options.lexerClass);
        h.append("std::stack<Node*> stack;");
        h.append("std::stack<int> states;");
        h.append("static std::vector<std::vector<int>> table;");
        h.append("");
        h.append("void initTable();");
        h.append("Node* next();");
        h.append("");
        h.append("public:");
        h.append("%s(%s& lexer);", options.parserClass, options.lexerClass);
        h.append("Node* parse();");
        h.down();
        h.append("};");
        if (options.namespace != null) {
            h.append("}");
        }
    }

    void writeSource() {
        cpp.append("#include \"%s.h\"", options.parserClass);
        cpp.append("#include <stdexcept>");
        cpp.append("");
        if (options.namespace != null) {
            cpp.append("namespace %s {", options.namespace);
        }
        cpp.append("static const int table_data[] = {%s};", join(tableData()));
        cpp.append("");
        cpp.append("static const int rhs_sizes[] = {%s};", join(rhsSizes()));
        cpp.append("");
        cpp.append("static const int ruleIds[] = {%s};", join(ruleIds()));
        cpp.append("");
        cpp.append("static const char* rule_names[] = {%s};", names());
        cpp.append("");
        cpp.append("static const int alt_map[] = {%s};", join(altMap()));
        cpp.append("");
        cpp.append("static const int isPlus[] = {%s};", join(isPlus()));
        cpp.append("");
        cpp.append("static const int isStar[] = {%s};", join(isStar()));
        cpp.append("");
        cpp.append("std::vector<std::vector<int>> %s::table;", options.parserClass);
        cpp.append("");
        cpp.append("static bool getBit(const int* arr, int idx) {");
        cpp.append("return ((arr[idx / 32] >> (idx % 32)) & 1) != 0;");
        cpp.append("}");
        cpp.append("");
        cpp.append("%s::%s(%s& lexer) : lexer(lexer) {", options.parserClass, options.parserClass, options.lexerClass);
        cpp.append("if (table.empty()) initTable();");
        cpp.append("}");
        cpp.append("");
        cpp.append("void %s::initTable() {", options.parserClass);
        cpp.append("int i = 0;");
        cpp.append("int states = table_data[i++];");
        cpp.append("int symbols = table_data[i++];");
        cpp.append("table.assign(states, std::vector<int>(symbols, 0));");
        cpp.append("int acc_state = table_data[i++];");
        cpp.append("int acc_count = table_data[i++];");
        cpp.append("while (acc_count-- > 0) {");
        cpp.append("table[acc_state][table_data[i++]] = 3;");
        cpp.append("}");
        cpp.append("int len = sizeof(table_data) / sizeof(table_data[0]);");
        cpp.append("int state = 0;");
        cpp.append("while (i < len) {");
        cpp.append("int sc = table_data[i++];");
        cpp.append("while (sc-- > 0) {");
        cpp.append("int symbol = table_data[i++];");
        cpp.append("int target = table_data[i++];");
        cpp.append("table[state][symbol] = (target << 2) | 1;");
        cpp.append("}");
        cpp.append("int rc = table_data[i++];");
        cpp.append("while (rc-- > 0) {");
        cpp.append("int act = table_data[i++];");
        cpp.append("int symc = table_data[i++];");
        cpp.append("while (symc-- > 0) {");
        cpp.append("table[state][table_data[i++]] = (act << 2) | 2;");
        cpp.append("}");
        cpp.append("}");
        cpp.append("state++;");
        cpp.append("}");
        cpp.append("}");
        cpp.append("");
        cpp.append("Node* %s::next() {", options.parserClass);
        cpp.append("return new Node(lexer.%s());", options.lexerFunction);
        cpp.append("}");
        cpp.append("");
        cpp.append("Node* %s::parse() {", options.parserClass);
        cpp.append("Node* symbol = next();");
        cpp.append("states.push(0);");
        cpp.append("int state = 0;");
        cpp.append("while (true) {");
        cpp.append("int action = table[state][symbol->id];");
        cpp.append("if (action == 0) {");
        cpp.append("throw std::runtime_error(\"error in \" + std::to_string(state) + \" sym=\" + symbol->toString());");
        cpp.append("}");
        cpp.append("if ((action & 3) == 1) {");
        cpp.append("//shift");
        cpp.append("action >>= 2;");
        cpp.append("stack.push(symbol);");
        cpp.append("states.push(action);");
        cpp.append("symbol = next();");
        cpp.append("state = action;");
        cpp.append("} else if ((action & 3) == 2) {");
        cpp.append("//reduce");
        cpp.append("action >>= 2;");
        cpp.append("Node* tmp = nullptr;");
        cpp.append("int size = rhs_sizes[action];");
        cpp.append("std::vector<Node*> rhs(size);");
        cpp.append("while (size-- > 0) {");
        cpp.append("Node* ch = stack.top();");
        cpp.append("stack.pop();");
        cpp.append("ch->parent = tmp;");
        cpp.append("rhs[size] = ch;");
        cpp.append("states.pop();");
        cpp.append("}");
        cpp.append("if (getBit(isPlus, action)) {");
        cpp.append("tmp = rhs[0];");
        cpp.append("tmp->children.push_back(rhs[1]);");
        cpp.append("rhs[1]->parent = tmp;");
        cpp.append("} else if (getBit(isStar, action)) {");
        cpp.append("tmp = rhs[0];");
        cpp.append("tmp->children.push_back(rhs[1]);");
        cpp.append("rhs[1]->parent = tmp;");
        cpp.append("} else {");
        cpp.append("tmp = new Node(ruleIds[action]);");
        cpp.append("tmp->alt = alt_map[action];");
        cpp.append("tmp->name = rule_names[action];");
        cpp.append("tmp->children = rhs;");
        cpp.append("}");
        cpp.append("stack.push(tmp);");
        cpp.append("state = states.top();");
        cpp.append("int act = table[state][tmp->id];");
        cpp.append("act >>= 2;");
        cpp.append("state = act;");
        cpp.append("states.push(state);");
        cpp.append("} else {");
        cpp.append("return stack.top();");
        cpp.append("}");
        cpp.append("}");
        cpp.append("}");
        if (options.namespace != null) {
            cpp.append("}");
        }
    }

    List<Integer> tableData() {
        var data = new java.util.ArrayList<Integer>();
        data.add(gen.lastId + 1);//state count
        data.add(idMap.lastId + 1);//symbol count

        //accept
        data.add(gen.acc.stateId);
        data.add(1);
        for (var item : gen.acc.kernel) {
            if (item.isReduce(gen.tree) && item.rule.ref.equals(gen.start.ref) && item.lookAhead.contains(ParserUtils.EOF)) {
                data.add(idMap.getId(ParserUtils.EOF));
                break;
            }
        }

        for (var set : gen.itemSets) {
            //shifts
            List<? extends LrTransition> shifts = set.transitions;
            data.add(shifts.size());
            for (var tr : shifts) {
                data.add(idMap.getId(tr.symbol));
                data.add(tr.target.stateId);
            }
            //reduces
            var list = set.getReduce();
            int count = list.size();
            if (gen.acc == set) {
                count--;
            }
            data.add(count);
            for (var reduce : list) {
                if (reduce.rule.ref.equals(gen.start.ref)) {
                    continue;
                }
                data.add(reduce.rule.index);
                data.add(reduce.lookAhead.size());
                for (var sym : reduce.lookAhead) {
                    data.add(idMap.getId(sym));
                }
            }
        }
        return data;
    }

    List<Integer> ruleIds() {
        var list = new java.util.ArrayList<Integer>();
        for (var decl : ruleSet) {
            list.add(idMap.getId(decl.ref));
        }
        return list;
    }

    List<Integer> rhsSizes() {
        var list = new java.util.ArrayList<Integer>();
        for (var decl : ruleSet) {
            if (LrItem.isEpsilon(decl)) {
                list.add(0);
            } else {
                list.add(decl.rhs.asSequence().size());
            }
        }
        return list;
    }

    List<Integer> altMap() {
        var list = new java.util.ArrayList<Integer>();
        for (var decl : ruleSet) {
            if (decl.which.isEmpty() || (decl.transformInfo != null && (decl.transformInfo.isOpt || decl.transformInfo.isStar || decl.transformInfo.isPlus))) {
                list.add(0);
            } else {
                list.add(decl.which.get());
            }
        }
        return list;
    }

    String names() {
        var sb = new StringBuilder();
        int i = 0;
        for (var decl : ruleSet) {
            if (i > 0) sb.append(", ");
            sb.append('"');
            if (decl.transformInfo != null) {
                sb.append(decl.transformInfo.orgName);
            } else {
                sb.append(decl.getName());
            }
            sb.append('"');
            i++;
        }
        return sb.toString();
    }

    List<Integer> isPlus() {
        var arr = new boolean[ruleSet.size()];
        int i = 0;
        for (var decl : ruleSet) {
            arr[i] = decl.transformInfo != null && decl.transformInfo.isPlus && decl.rhs.isSequence() && decl.rhs.asSequence().size() == 2;
            i++;
        }
        return toList(LexerGenerator.makeIntArr(arr));
    }

    List<Integer> isStar() {
        var arr = new boolean[ruleSet.size()];
        int i = 0;
        for (var decl : ruleSet) {
            arr[i] = decl.transformInfo != null && decl.transformInfo.isStar && decl.rhs.asSequence().get(0).isName();
            i++;
        }
        return toList(LexerGenerator.makeIntArr(arr));
    }

    List<Integer> toList(int[] arr) {
        var list = new java.util.ArrayList<Integer>();
        for (int i : arr) list.add(i);
        return list;
    }

    String join(List<Integer> data) {
        var sb = new StringBuilder();
        for (int i = 0; i < data.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(i % 40 == 39 && i < data.size() - 1 ? "\n" : "");
            sb.append(data.get(i));
        }
        return sb.toString();
    }

    void writeNode() throws IOException {
        var w = new CodeWriter(true);
        w.append("#pragma once");
        w.append("");
        w.append("#include <string>");
        w.append("#include <vector>");
        w.append("#include <sstream>");
        w.append("#include \"%s.h\"", options.tokenClass);
        w.append("");
        if (options.namespace != null) {
            w.append("namespace %s {", options.namespace);
        }
        w.append("//a token or a rule");
        w.append("class Node {");
        w.append("public:");
        w.append("%s* token = nullptr;", options.tokenClass);
        w.append("std::string name;");
        w.append("int id = 0;");
        w.append("int alt = 0;");
        w.append("std::vector<Node*> children;");
        w.append("Node* parent = nullptr;");
        w.append("");
        w.append("Node(int id) : id(id) {");
        w.append("}");
        w.append("Node(%s* token) : token(token), id(token->type), name(token->name) {", options.tokenClass);
        w.append("}");
        w.append("");
        w.append("std::string toString() {");
        w.append("std::stringstream sb;");
        w.append("if (token != nullptr) {");
        w.append("sb << \"'\" << token->value << \"'\";");
        w.append("} else {");
        w.append("sb << name;");
        w.append("if (alt != 0) {");
        w.append("sb << \"#\" << alt;");
        w.append("}");
        w.append("sb << \"{\";");
        w.append("for (size_t i = 0; i < children.size(); i++) {");
        w.append("if (i > 0) {");
        w.append("sb << \", \";");
        w.append("}");
        w.append("sb << children[i]->toString();");
        w.append("}");
        w.append("sb << \"}\";");
        w.append("}");
        w.append("return sb.str();");
        w.append("}");
        w.down();
        w.append("};");
        if (options.namespace != null) {
            w.append("}");
        }
        Utils.write(w.get(), new File(options.outDir, "Node.h"));
    }

    void writeSymbols() throws IOException {
        var w = new CodeWriter(true);
        w.append("#pragma once");
        w.append("");
        if (options.namespace != null) {
            w.append("namespace %s {", options.namespace);
        }
        w.append("namespace Symbols {");
        for (int id = 0; id <= idMap.lastId; id++) {
            var name = idMap.getName(id);
            if (mesut.parserx.gen.ParserUtils.isEof(name) || name.name.equals(LrDFAGen.startName)) continue;
            w.append("constexpr int %s = %d;", id == 0 ? "EOF_" : name.name, id);
        }
        w.append("}");
        if (options.namespace != null) {
            w.append("}");
        }
        Utils.write(w.get(), new File(options.outDir, "Symbols.h"));
    }
}
