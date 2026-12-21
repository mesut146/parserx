package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.BaseVisitor;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Sequence;
import mesut.parserx.nodes.Tree;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

//make la set for non start rules
public class LaFinder extends BaseVisitor<Void, Void> {

    public Tree tree;
    Set<Name> set = new HashSet<>();
    Name ref;
    //cache shared by one computation, prevents infinite recursion on cyclic rules
    Map<Name, Set<Name>> done;

    public LaFinder(Tree tree, Map<Name, Set<Name>> done) {
        this.tree = tree;
        this.done = done;
    }

    public static Set<Name> computeLa(Name ref, Tree tree) {
        return computeLa(ref, tree, new HashMap<>());
    }

    static Set<Name> computeLa(Name ref, Tree tree, Map<Name, Set<Name>> done) {
        var finder = new LaFinder(tree, done);
        finder.ref = ref;
        if (done.containsKey(ref)) return done.get(ref);
        done.put(ref, finder.set);
        if (ref.equals(tree.start)) {
            finder.set.add(ParserUtils.dollar);
        }
        for (var decl : tree.rules) {
            //if (decl.ref.equals(ref)) continue;
            finder.curRule = decl;
            decl.rhs.accept(finder, null);
        }
        return finder.set;
    }

    @Override
    public Void visitSequence(Sequence seq, Void arg) {
        for (int i = 0; i < seq.size(); i++) {
            var ch = seq.get(i);
            var match = false;
            if (ch.equals(ref)) {
                if (i < seq.size() - 1) {
                    Sequence rest = new Sequence(seq.list.subList(i + 1, seq.size()));
                    set.addAll(FirstSet.tokens(rest, tree));
                    if (FirstSet.canBeEmpty(rest, tree)) {
                        set.addAll(computeLa(curRule.ref, tree, done));
                    }
                }
                match = true;
            } else if (ch.isRegex() && ch.asRegex().node.equals(ref)) {
                match = true;
                var regex = ch.asRegex();
                if (!regex.isOptional()) {
                    set.addAll(FirstSet.tokens(regex.node, tree));
                }
                if (i < seq.size() - 1) {
                    var rest = new Sequence(seq.list.subList(i + 1, seq.size()));
                    if (FirstSet.canBeEmpty(rest, tree)) {
                        set.addAll(computeLa(curRule.ref, tree, done));
                    }
                    set.addAll(FirstSet.tokens(rest, tree));
                }
            }
            if (match && i == seq.size() - 1) {
                set.addAll(computeLa(curRule.ref, tree, done));
            }
        }
        return null;
    }
}
