package mesut.parserx.gen.rdp;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.*;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

//computes FOLLOW token sets for rules so rdp choice prediction can prefer
//alternatives whose next token is valid in the caller context.
public class RdpFollowSet {
    Tree tree;
    Map<Name, Set<Name>> follow = new LinkedHashMap<>();

    RdpFollowSet(Tree tree) {
        this.tree = tree;
    }

    public static Map<Name, Set<Name>> compute(Tree tree) {
        var res = new RdpFollowSet(tree);
        res.run();
        return res.follow;
    }

    void run() {
        if (tree.rules.isEmpty()) return;
        for (var decl : tree.rules) {
            follow.computeIfAbsent(decl.ref, k -> new LinkedHashSet<>());
        }
        var start = tree.start != null ? tree.start : tree.rules.get(0).ref;
        follow.computeIfAbsent(start, k -> new LinkedHashSet<>()).add(ParserUtils.EOF);

        boolean changed;
        do {
            changed = false;
            for (var decl : tree.rules) {
                changed |= visit(decl.rhs, follow.get(decl.ref));
            }
        } while (changed);
    }

    boolean visit(Node node, Set<Name> after) {
        if (node == null || node.isEpsilon()) return false;
        if (node.isName()) {
            var name = node.asName();
            if (name.isToken) return false;
            return follow.computeIfAbsent(name, k -> new LinkedHashSet<>()).addAll(after);
        }
        if (node.isSequence()) {
            return visitSequence(node.asSequence(), after);
        }
        if (node.isOr()) {
            boolean changed = false;
            for (var ch : node.asOr()) {
                changed |= visit(ch, after);
            }
            return changed;
        }
        if (node.isGroup()) {
            return visit(node.asGroup().node, after);
        }
        if (node.isRegex()) {
            var regex = node.asRegex();
            var innerAfter = new LinkedHashSet<Name>();
            if (!regex.isOptional()) {
                innerAfter.addAll(FirstSet.tokens(regex.node, tree));
            }
            innerAfter.addAll(after);
            return visit(regex.node, innerAfter);
        }
        if (node instanceof Factored) return false;
        return false;
    }

    boolean visitSequence(Sequence seq, Set<Name> after) {
        boolean changed = false;
        Set<Name> cur = new LinkedHashSet<>(after);
        for (int i = seq.size() - 1; i >= 0; i--) {
            var ch = seq.get(i);
            changed |= visit(ch, cur);
            var next = new LinkedHashSet<Name>(FirstSet.tokens(ch, tree));
            if (FirstSet.canBeEmpty(ch, tree)) {
                next.addAll(cur);
            }
            cur = next;
        }
        return changed;
    }
}
