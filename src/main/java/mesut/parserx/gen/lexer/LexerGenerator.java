package mesut.parserx.gen.lexer;

import mesut.parserx.dfa.Minimization;
import mesut.parserx.dfa.NFA;
import mesut.parserx.gen.Lang;
import mesut.parserx.gen.IdMap;
import mesut.parserx.nodes.ModeBlock;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.TokenDecl;
import mesut.parserx.nodes.Tree;

import java.io.IOException;
import java.util.Map;
import java.util.TreeSet;

public class LexerGenerator {
    public IdMap idMap = new IdMap();
    public NFA dfa;
    public Tree tree;
    //state -> id
    public int[] idArr;
    //name -> id pairs
    public TreeSet<Map.Entry<Name, Integer>> tokens;
    //acc state -> new mode state
    public int[] mode_arr;
    //final state -> action
    public String[] actions;
    Lang target;

    public LexerGenerator(Tree tree, Lang target) {
        this.tree = tree;
        this.target = target;
    }

    public static LexerGenerator gen(Tree tree, Lang target) throws IOException {
        var gen = new LexerGenerator(tree, target);
        gen.generate();
        return gen;
    }

    public void generate() throws IOException {
        dfa = tree.makeNFA().dfa();
        if (tree.options.minimize) {
            dfa = Minimization.optimize(this.dfa);
        }
        nameAndId();
        skipList();
        modes();
        actions();
        more();
        if (target == Lang.JAVA) {
            new JavaLexer(this).gen();
        } else if (target == Lang.CPP) {
            new CppLexer().gen(this);
        }
    }

    public int[] acc() {
        var arr = new boolean[dfa.lastState + 1];
        for (var state : dfa.it()) {
            arr[state.id] = state.accepting;
        }
        return mesut.parserx.gen.CodeUtils.makeIntArr(arr);
    }

    public int[] more() {
        var arr = new boolean[dfa.lastState + 1];
        for (var state : dfa.it()) {
            if (state.decl != null && state.decl.isMore) {
                arr[state.id] = true;
            }
        }
        return mesut.parserx.gen.CodeUtils.makeIntArr(arr);
    }

    private void actions() {
        actions = new String[dfa.lastState + 1];
        for (var token : tree.getTokens()) {
            if (!token.rhs.isSequence()) continue;
            var seq = token.rhs.asSequence();
            var last = seq.get(seq.size() - 1);
            if (last.action == null) continue;
            for (var state : dfa.it()) {
                if (state.decl != null && state.decl == token) {
                    actions[state.id] = last.action;
                    break;
                }
            }
        }
    }

    private void modes() {
        mode_arr = new int[dfa.lastState + 1];
        for (var state : dfa.it()) {
            if (!state.accepting) continue;
            if (state.decl.mode != null) {
                mode_arr[state.id] = dfa.modes.get(state.decl.mode).id;
            } else {
                //preserve mode
                var mb = getModeBlock(state.decl);
                if (mb == null) {
                    //global token -> DEFAULT
                    mode_arr[state.id] = dfa.initialState.id;
                } else {
                    //mode token -> same mode
                    mode_arr[state.id] = dfa.modes.get(mb.name).id;
                }
            }
        }
    }

    ModeBlock getModeBlock(TokenDecl decl) {
        for (var tb : tree.tokenBlocks) {
            for (var mb : tb.modeBlocks) {
                if (mb.tokens.contains(decl)) return mb;
            }
        }
        return null;
    }

    public int[] skipList() {
        var arr = new boolean[dfa.lastState + 1];
        for (var state : dfa.it()) {
            if (state.decl != null && state.decl.isSkip) {
                arr[state.id] = true;
            }
        }
        return mesut.parserx.gen.CodeUtils.makeIntArr(arr);
    }

    private void nameAndId() {
        //generate name and id list
        idMap.genSymbolIds(dfa.tree);

        idArr = new int[dfa.lastState + 1];//state->id
        for (var state : dfa.it()) {
            //make id for token
            if (state.accepting) {
                idArr[state.id] = idMap.getId(new Name(state.name, true));
            }
        }
        //sort tokens by id
        tokens = new TreeSet<>(Map.Entry.comparingByValue());
        for (var entry : idMap.map.entrySet()) {
            if (entry.getKey().isToken) {
                tokens.add(entry);
            }
        }
    }

}
