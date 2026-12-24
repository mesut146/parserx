package mesut.parserx.gen.rdp;

import mesut.parserx.gen.*;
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

//ordered-choice backtracking recursive descent java parser generator
public class RdpCodeGenJava {
    Tree tree;
    Options options;
    CodeWriter w = new CodeWriter(true);
    IdMap idMap;
    boolean hasMemo;
    RdpFollowSet followSet;
    RdpFollowTable followTable;
    Set<Name> badMemoRules = new HashSet<>();

    //rules with parameters, recursion-control or side-effecting nodes cannot be memoized safely
    boolean canMemo(RuleDecl decl) {
        if (!decl.parameterList.isEmpty() || decl.recInfo != null) return false;
        if (badMemoRules.contains(decl.ref)) return false;
        return !hasSpecial(decl.rhs);
    }

    static boolean hasSpecial(Node node) {
        if (node == null) return false;
        if (node.action != null) return true;
        if (node instanceof Factored) return true;
        if (node.isName()) return !node.asName().args2.isEmpty();
        if (node.isSequence()) {
            for (var ch : node.asSequence()) {
                if (hasSpecial(ch)) return true;
            }
        } else if (node.isOr()) {
            for (var ch : node.asOr()) {
                if (hasSpecial(ch)) return true;
            }
        } else if (node.isGroup()) {
            return hasSpecial(node.asGroup().node);
        } else if (node.isRegex()) {
            return hasSpecial(node.asRegex().node);
        }
        return false;
    }

    //a rule that can reach actions/factored nodes directly or through calls must
    //not be memoized, otherwise speculative calls can skip side effects.
    static Set<Name> computeMemoExclusions(Tree tree) {
        var bad = new HashSet<Name>();
        for (var decl : tree.rules) {
            if (hasSpecial(decl.rhs)) bad.add(decl.ref);
        }
        boolean changed;
        do {
            changed = false;
            for (var decl : tree.rules) {
                if (bad.contains(decl.ref)) continue;
                if (referencesBad(decl.rhs, bad)) {
                    bad.add(decl.ref);
                    changed = true;
                }
            }
        } while (changed);
        return bad;
    }

    static boolean referencesBad(Node node, Set<Name> bad) {
        if (node == null) return false;
        if (node.isName()) {
            var name = node.asName();
            return !name.isToken && bad.contains(name);
        }
        if (node.isSequence()) {
            for (var ch : node.asSequence()) {
                if (referencesBad(ch, bad)) return true;
            }
        } else if (node.isOr()) {
            for (var ch : node.asOr()) {
                if (referencesBad(ch, bad)) return true;
            }
        } else if (node.isGroup()) {
            return referencesBad(node.asGroup().node, bad);
        } else if (node.isRegex()) {
            return referencesBad(node.asRegex().node, bad);
        }
        return false;
    }

    public RdpCodeGenJava(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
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
        badMemoRules = computeMemoExclusions(tree);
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

    String tokenIdExpr(Name name) {
        return ParserUtils.isEof(name) ? "Tokens.EOF" : "Tokens." + name.name;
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

    String headerWithFollow(RuleDecl decl) {
        var header = ParserGen.ruleHeader(decl);
        int idx = header.lastIndexOf(')');
        var before = header.substring(0, idx);
        var sep = decl.parameterList.isEmpty() ? "" : ", ";
        return before + sep + "RdpFollow followCtx)";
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
        w.append("static final class RdpFollow {");
        w.append("final int[] tokens;");
        w.append("final RdpFollow parent;");
        w.append("final int id;");
        w.append("RdpFollow(int[] tokens, RdpFollow parent, int id) {");
        w.append("this.tokens = tokens;");
        w.append("this.parent = parent;");
        w.append("this.id = id;");
        w.append("}");
        w.append("boolean has(int token) {");
        w.append("for (RdpFollow f = this; f != null; f = f.parent) {");
        w.append("for (int t : f.tokens) if (t == token) return true;");
        w.append("}");
        w.append("return false;");
        w.append("}");
        w.append("}");
        w.append("static final RdpFollow rdpFollowEmpty = new RdpFollow(new int[0], null, 0);");
        for (var entry : followTable.entries()) {
            var refs = entry.tokens.stream().map(this::tokenIdExpr).collect(Collectors.joining(", "));
            w.append("static final int[] rdpFollowTokens%d = {%s};", entry.id, refs);
            w.append("static final RdpFollow rdpFollowConst%d = new RdpFollow(rdpFollowTokens%d, null, %d);", entry.id, entry.id, entry.id + 1);
        }
        w.append("java.util.HashMap<Long, RdpFollow> followCache = new java.util.HashMap<>();");
        w.append("int nextFollowId = %d;", followTable.entries().size() + 1);
        w.append("RdpFollow followUnion(RdpFollow direct, RdpFollow parent) {");
        w.append("long key = ((long) direct.id << 32) | (parent.id & 0xffffffffL);");
        w.append("RdpFollow res = followCache.get(key);");
        w.append("if (res == null) {");
        w.append("res = new RdpFollow(direct.tokens, parent, nextFollowId++);");
        w.append("followCache.put(key, res);");
        w.append("}");
        w.append("return res;");
        w.append("}");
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
            w.append("static final class MemoKey {");
            w.append("final int ruleId; final int pos; final int followId;");
            w.append("MemoKey(int ruleId, int pos, int followId) {");
            w.append("this.ruleId = ruleId; this.pos = pos; this.followId = followId;");
            w.append("}");
            w.append("public int hashCode() {");
            w.append("return (ruleId * 31 + pos) * 31 + followId;");
            w.append("}");
            w.append("public boolean equals(Object o) {");
            w.append("if (!(o instanceof MemoKey)) return false;");
            w.append("MemoKey k = (MemoKey) o;");
            w.append("return ruleId == k.ruleId && pos == k.pos && followId == k.followId;");
            w.append("}");
            w.append("}");
            w.append("static class Memo {");
            w.append("boolean ok; int end; Object node; String message; int failPos; String failMsg;");
            w.append("Memo(boolean ok, int end, Object node, String message, int failPos, String failMsg) {");
            w.append("this.ok = ok; this.end = end; this.node = node; this.message = message; this.failPos = failPos; this.failMsg = failMsg;");
            w.append("}");
            w.append("}");
            w.append("java.util.HashMap<MemoKey, Memo> memo = new java.util.HashMap<>();");
            w.append("");
        }
    }

    void ruleMethod(RuleDecl decl, int ruleId) {
        var memo = canMemo(decl);
        w.append("public %s %s throws IOException {", decl.retType, ParserGen.ruleHeader(decl));
        w.append("return %s;", wrapperCall(decl));
        w.append("}");
        w.append("public %s %s throws IOException {", decl.retType, headerWithFollow(decl));
        if (memo) {
            w.append("int memoPos = ts.position();");
            w.append("MemoKey memoKey = new MemoKey(%d, memoPos, followCtx.id);", ruleId);
            w.append("Memo memoEntry = memo.get(memoKey);");
            w.append("if (memoEntry != null) {");
            w.append("if (memoEntry.ok) {");
            w.append("ts.reset(memoEntry.end);");
            w.append("return (%s) memoEntry.node;", decl.retType);
            w.append("}");
            w.append("if (memoEntry.failMsg != null && memoEntry.failPos >= farthestPos) {");
            w.append("farthestPos = memoEntry.failPos;");
            w.append("farthestMsg = memoEntry.failMsg;");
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
        var writer = new RdpWriterJava(w, tree, followSet, followTable);
        writer.writeRuleBody(decl);
        if (memo) {
            w.append("memo.put(memoKey, new Memo(true, ts.mark(), res, null, -1, null));");
            w.append("} catch (ParseFailure memoEx) {");
            w.append("int memoFailPos = farthestPos;");
            w.append("String memoFailMsg = farthestMsg;");
            w.append("memo.put(memoKey, new Memo(false, 0, null, memoEx.getMessage(), memoFailPos, memoFailMsg));");
            w.append("throw memoEx;");
            w.append("}");
        }
        w.append("return res;");
        w.append("}");
        w.append("");
    }
}
