package mesut.parserx.gen.rdp;

import mesut.parserx.gen.*;
import mesut.parserx.gen.IdMap;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lldfa.ParserGen;
import mesut.parserx.gen.lldfa.RecursionHandler;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

//ordered-choice backtracking recursive descent c++ parser generator
public class RdpCodeGenCpp {
    public static final String TOKEN_STREAM = "TokenStream";
    Tree tree;
    Options options;
    CodeWriter h = new CodeWriter(true);
    CodeWriter cpp = new CodeWriter(true);
    IdMap idMap;
    String parserClass;
    boolean hasMemo;
    RdpFollowSet followSet;
    RdpFollowTable followTable;
    Set<Name> badMemoRules = new HashSet<>();

    boolean canMemo(RuleDecl decl) {
        if (!decl.parameterList.isEmpty() || decl.recInfo != null) return false;
        if (badMemoRules.contains(decl.ref)) return false;
        return !RdpCodeGenJava.hasSpecial(decl.rhs);
    }

    public RdpCodeGenCpp(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
        this.parserClass = options.parserClass;
    }

    RdpFollowTable buildFollowTable() {
        var table = new RdpFollowTable();
        for (var ctx : followSet.contexts()) {
            table.add(ctx.direct);
        }
        for (var decl : tree.rules) {
            table.add(followSet.ruleFollow(decl.ref));
        }
        return table;
    }

    public void gen() throws IOException {
        new RecursionHandler(tree).handleAll();
        followSet = RdpFollowSet.compute(tree);
        followTable = buildFollowTable();
        badMemoRules = RdpCodeGenJava.computeMemoExclusions(tree);
        idMap = LexerGenerator.gen(tree, Lang.CPP).idMap;
        hasMemo = false;
        for (var decl : tree.rules) {
            if (canMemo(decl)) hasMemo = true;
        }
        writeTokens();
        writeTokenStream();
        header();
        writeSource();
        Utils.write(h.get(), new File(options.outDir, parserClass + ".h"));
        Utils.write(cpp.get(), new File(options.outDir, parserClass + ".cpp"));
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
        h.append("#include <stdexcept>");
        h.append("#include <unordered_map>");
        h.append("#include <memory>");
        h.append("#include \"%s.h\"", options.lexerClass);
        h.append("#include \"%s.h\"", TOKEN_STREAM);
        h.append("#include \"Tokens.h\"");
        h.append("#include \"%s.h\"", options.astClass);
        h.append("");
        options.openNamespace(h);
        h.append("struct ParseFailure : std::runtime_error {");
        h.append("ParseFailure(const std::string& message) : std::runtime_error(message) {}");
        h.append("};");
        h.append("");
        h.append("struct RdpFollow {");
        h.append("const int* tokens;");
        h.append("int size;");
        h.append("const RdpFollow* parent;");
        h.append("int id;");
        h.append("bool has(int token) const {");
        h.append("for (const RdpFollow* f = this; f != nullptr; f = f->parent) {");
        h.append("for (int i = 0; i < f->size; i++) if (f->tokens[i] == token) return true;");
        h.append("}");
        h.append("return false;");
        h.append("}");
        h.down();
        h.append("};");
        h.append("");
        h.append("class %s {", parserClass);
        h.append("%s ts;", TOKEN_STREAM);
        h.append("int farthestPos = -1;");
        h.append("std::string farthestMsg;");
        h.append("std::unordered_map<long long, std::unique_ptr<RdpFollow>> followCache;");
        h.append("int nextFollowId;");
        if (hasMemo) {
            h.append("struct MemoKey { int ruleId; int pos; int followId; bool operator==(const MemoKey& o) const { return ruleId == o.ruleId && pos == o.pos && followId == o.followId; } };");
            h.append("struct MemoKeyHash { size_t operator()(const MemoKey& k) const { return (size_t) ((k.ruleId * 31u + (unsigned) k.pos) * 31u + (unsigned) k.followId); } };");
            h.append("struct MemoEntry { bool ok; int end; void* node; std::string message; int failPos; std::string failMsg; };");
            h.append("std::unordered_map<MemoKey, MemoEntry, MemoKeyHash> memo;");
        }
        h.append("");
        h.append("ParseFailure fail(const std::string& message);");
        h.append("ParseFailure reportFailure(const std::string& fallback);");
        h.append("const RdpFollow& followUnion(const RdpFollow& direct, const RdpFollow& parent);");
        h.append("");
        h.append("public:");
        h.append("%s(%s& lexer);", parserClass, options.lexerClass);
        h.append("%s* expect(int type, const std::string& name);", options.tokenClass);
        h.append("");
        for (var decl : tree.rules) {
            h.append("%s* %s;", decl.retType.cpp(), ruleHeader(decl));
            h.append("%s* %s;", decl.retType.cpp(), headerWithFollow(decl));
        }
        h.down();
        h.append("};");
        options.closeNamespace(h);
    }

    String ruleHeader(RuleDecl decl) {
        return ParserGen.ruleHeader(decl, true);
    }

    String headerWithFollow(RuleDecl decl) {
        var header = ruleHeader(decl);
        int idx = header.lastIndexOf(')');
        var before = header.substring(0, idx);
        var sep = decl.parameterList.isEmpty() ? "" : ", ";
        return before + sep + "const RdpFollow& followCtx)";
    }

    String tokenIdExpr(Name name) {
        return ParserUtils.isEof(name) ? "Tokens::EOF_" : "Tokens::" + name.name;
    }

    String defaultFollowExpr(RuleDecl decl) {
        var entry = followTable.get(followSet.ruleFollow(decl.ref));
        return entry == null ? "rdpFollowEmpty" : "rdpFollowConst" + entry.id;
    }

    String wrapperCall(RuleDecl decl) {
        var args = decl.parameterList.stream().map(p -> p.name).collect(Collectors.joining(", "));
        var def = defaultFollowExpr(decl);
        if (!args.isEmpty()) args += ", ";
        return decl.ref.name + "(" + args + def + ")";
    }

    void writeFollowSets() {
        cpp.append("static const RdpFollow rdpFollowEmpty{nullptr, 0, nullptr, 0};");
        for (var entry : followTable.entries()) {
            var refs = entry.tokens.stream().map(this::tokenIdExpr).collect(Collectors.joining(", "));
            cpp.append("static const int rdpFollowTokens%d[] = {%s};", entry.id, refs);
            cpp.append("static const RdpFollow rdpFollowConst%d{rdpFollowTokens%d, %d, nullptr, %d};", entry.id, entry.id, entry.size(), entry.id + 1);
        }
        cpp.append("");
    }

    void writeSource() {
        cpp.append("#include \"%s.h\"", parserClass);
        cpp.append("#include <stdexcept>");
        cpp.append("");
        options.openNamespace(cpp);
        writeFollowSets();
        cpp.append("%s::%s(%s& lexer) : ts(lexer), nextFollowId(%d) {", parserClass, parserClass, options.lexerClass, followTable.entries().size() + 1);
        cpp.append("}");
        cpp.append("");
        cpp.append("const RdpFollow& %s::followUnion(const RdpFollow& direct, const RdpFollow& parent) {", parserClass);
        cpp.append("long long key = ((long long) direct.id << 32) | (unsigned int) parent.id;");
        cpp.append("auto it = followCache.find(key);");
        cpp.append("if (it != followCache.end()) return *it->second;");
        cpp.append("auto res = std::make_unique<RdpFollow>(RdpFollow{direct.tokens, direct.size, &parent, nextFollowId++});");
        cpp.append("const RdpFollow& ref = *res;");
        cpp.append("followCache.emplace(key, std::move(res));");
        cpp.append("return ref;");
        cpp.append("}");
        cpp.append("");
        cpp.append("ParseFailure %s::fail(const std::string& message) {", parserClass);
        cpp.append("int pos = ts.position();");
        cpp.append("if (pos >= farthestPos) {");
        cpp.append("farthestPos = pos;");
        cpp.append("farthestMsg = message;");
        cpp.append("}");
        cpp.append("return ParseFailure(message);");
        cpp.append("}");
        cpp.append("");
        cpp.append("ParseFailure %s::reportFailure(const std::string& fallback) {", parserClass);
        cpp.append("if (farthestPos >= 0) return ParseFailure(farthestMsg + \" at \" + std::to_string(farthestPos));");
        cpp.append("return ParseFailure(fallback);");
        cpp.append("}");
        cpp.append("");
        cpp.append("%s* %s::expect(int type, const std::string& name) {", options.tokenClass, parserClass);
        cpp.append("if (ts.la->type != type) throw fail(\"unexpected token: \" + ts.la->toString() + \" expecting: \" + name);");
        cpp.append("return ts.consume(type, name);");
        cpp.append("}");
        cpp.append("");
        int ruleId = 0;
        for (var decl : tree.rules) {
            var memo = canMemo(decl);
            cpp.append("%s* %s::%s {", decl.retType.cpp(), parserClass, ruleHeader(decl));
            cpp.append("return %s;", wrapperCall(decl));
            cpp.append("}");
            cpp.append("%s* %s::%s {", decl.retType.cpp(), parserClass, headerWithFollow(decl));
            if (memo) {
                cpp.append("int memoPos = ts.position();");
                cpp.append("MemoKey memoKey{%d, memoPos, followCtx.id};", ruleId);
                cpp.append("auto memoIt = memo.find(memoKey);");
                cpp.append("if (memoIt != memo.end()) {");
                cpp.append("auto& m = memoIt->second;");
                cpp.append("if (m.ok) {");
                cpp.append("ts.reset(m.end);");
                cpp.append("return static_cast<%s*>(m.node);", decl.retType.cpp());
                cpp.append("}");
                cpp.append("if (!m.failMsg.empty() && m.failPos >= farthestPos) {");
                cpp.append("farthestPos = m.failPos;");
                cpp.append("farthestMsg = m.failMsg;");
                cpp.append("}");
                cpp.append("throw ParseFailure(m.message);");
                cpp.append("}");
            }
            if (decl.recInfo != null && (decl.recInfo.isState || decl.recInfo.isRec)) {
                cpp.append("%s* res = nullptr;", decl.retType.cpp());
            } else {
                cpp.append("%s* res = new %s();", decl.retType.cpp(), decl.retType.cpp());
            }
            if (memo) {
                cpp.append("try {");
            }
            var writer = new RdpWriterCpp(cpp, tree, followSet, followTable);
            writer.writeRuleBody(decl);
            if (memo) {
                cpp.append("memo[memoKey] = MemoEntry{true, ts.mark(), (void*) res, \"\", -1, \"\"};");
                cpp.append("} catch (ParseFailure& memoEx) {");
                cpp.append("int memoFailPos = farthestPos;");
                cpp.append("std::string memoFailMsg = farthestMsg;");
                cpp.append("memo[memoKey] = MemoEntry{false, 0, nullptr, memoEx.what(), memoFailPos, memoFailMsg};");
                cpp.append("throw;");
                cpp.append("}");
            }
            cpp.append("return res;");
            cpp.append("}");
            cpp.append("");
            ruleId++;
        }
        options.closeNamespace(cpp);
    }
}
