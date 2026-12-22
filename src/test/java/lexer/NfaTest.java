package lexer;

import common.Env;
import mesut.parserx.dfa.Minimization;
import mesut.parserx.dfa.NFA;
import mesut.parserx.gen.Lang;
import mesut.parserx.gen.lldfa.ParserGen;
import mesut.parserx.nodes.*;
import mesut.parserx.parser.AstVisitor;
import mesut.parserx.parser.Lexer;
import mesut.parserx.parser.Parser;
import mesut.parserx.regex.RegexBuilder;
import mesut.parserx.utils.Log;
import mesut.parserx.utils.Utils;
import org.junit.Assert;
import org.junit.Ignore;
import org.junit.Test;
import parser.Builder;

import java.io.*;
import java.util.logging.Level;

public class NfaTest {

    static Node makeRegex(String regex) throws IOException {
        return new AstVisitor().visitRhs(new Parser(new Lexer(new StringReader(regex))).rhs());
    }

    @Test
    public void splitRanges() throws IOException {
        Tree tree = new Tree();
        var block = new TokenBlock();
        tree.tokenBlocks.add(block);
        tree.addToken(new TokenDecl("hex", makeRegex("[a-f]")), block);
        tree.addToken(new TokenDecl("rest", makeRegex("[b-z]")), block);
        tree.makeNFA().dump(new PrintWriter(System.out));
    }

    void check(NFA nfa, int state, String input, int... target) {
        var st = nfa.getState(state);
        var in = nfa.getAlphabet().getId(new StringNode(input));
        var targets = nfa.getTargets(st, in);
        for (var trg : target) {
            Assert.assertTrue(targets.contains(nfa.getState(trg)));
        }
    }

    @Test
    public void reader() throws Exception {
        NFA nfa = NFA.read(Env.getResFile("fsm/in.nfa"));
        check(nfa, 0, "a", 0, 1);
        check(nfa, 0, "b", 0);
        check(nfa, 1, "b", 2);
    }


    @Test
    public void endNfa() throws Exception {
        //nfa with named final states used by lexer actions
        NFA nfa = NFA.read(Env.getResFile("lexer/end.nfa"));
        Assert.assertTrue(nfa.getState(4).accepting);
        Assert.assertEquals("END", nfa.getState(4).name);
        Assert.assertTrue(nfa.getState(1).accepting);
        Assert.assertEquals("ACTION", nfa.getState(1).name);
    }

    @Test
    public void lineComment() throws IOException {
        NFA nfa = NFA.read("start=0\nfinal=2\n0->1,/\n1->2,/\n2->2,[^\\n]");
        Node node = new RegexBuilder(nfa).buildRegex();
        //Assert.assertEquals("\"/\" \"/\" [^\\n]*", node.toString());
        Assert.assertEquals("\"/\" \"/\" [^\\u0000-\\t\\u000b-\\uffff]*", node.toString());
    }

    @Test
    public void dot() throws IOException {
        Tree tree = Env.tree("lexer/skip.g");
        var nfa = tree.makeNFA().dfa();
        var dot = Env.dotFile("skip");
        nfa.dot(dot);
        Utils.runDot(dot);
    }


    static String run(NFA nfa, String input) {
        var state = nfa.initialState;
        for (char ch : input.toCharArray()) {
            Integer id = null;
            for (var e : nfa.getAlphabet().map.entrySet()) {
                var node = e.getKey();
                if (node.isString() && node.asString().value.equals(String.valueOf(ch))) {
                    id = e.getValue();
                    break;
                }
                if (node.isRange() && ch >= node.asRange().start && ch <= node.asRange().end) {
                    id = e.getValue();
                    break;
                }
            }
            if (id == null) return "no";
            var target = nfa.getTarget(state, id);
            if (target == null) return "no";
            state = target;
        }
        return state.accepting ? "acc:" + state.name : "no";
    }

    @Test
    public void hopcroft() throws Exception {
        NFA dfa = NFA.read(Env.getResFile("fsm/dfa2.dfa"));
        NFA min = Minimization.Hopcroft(dfa);
        dfa.dump();
        min.dump();
        min.dot(Env.dotFile("dfa1"));

        //same language and same token names for every input up to len 6
        for (int len = 0; len <= 6; len++) {
            for (int i = 0; i < (1 << len); i++) {
                var sb = new StringBuilder();
                for (int j = 0; j < len; j++) {
                    sb.append(((i >> j) & 1) == 0 ? '0' : '1');
                }
                var input = sb.toString();
                Assert.assertEquals("input: " + input, run(dfa, input), run(min, input));
            }
        }
        Assert.assertTrue(min.lastState <= dfa.lastState);
    }

    @Test
    @Ignore
    public void minimizeMy() throws Exception {
        NFA dfa = NFA.read(Env.getResFile("fsm/min.dfa"));
        dfa.dump();
        Minimization.optimize(dfa).dump();
    }

    @Test
    public void loop() throws Exception {
        Tree tree = Env.tree("fsm/loop.g");
        NFA dfa = tree.makeNFA().dfa();
        //dfa = Minimization.Hopcroft(dfa);
        dfa = Minimization.optimize(dfa);
        dfa.dot(Env.dotFile("dfa1"));
        dfa.dump();
    }
}
