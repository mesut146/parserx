package mesut.parserx.gen.rdp;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.*;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

//computes FOLLOW token sets for rules and context-sensitive follow information
//for each node so rdp choice prediction can use the actual caller continuation.
public class RdpFollowSet {
    public static class Ctx {
        public final Set<Name> direct;
        public final boolean inherit;

        Ctx(Set<Name> direct, boolean inherit) {
            this.direct = Collections.unmodifiableSet(new LinkedHashSet<>(direct));
            this.inherit = inherit;
        }
    }

    Tree tree;
    Map<Name, Set<Name>> follow = new LinkedHashMap<>();
    Map<Node, Ctx> contexts = new IdentityHashMap<>();

    RdpFollowSet(Tree tree) {
        this.tree = tree;
    }

    public static RdpFollowSet compute(Tree tree) {
        var res = new RdpFollowSet(tree);
        res.run();
        return res;
    }

    public Set<Name> ruleFollow(Name rule) {
        return follow.getOrDefault(rule, Collections.emptySet());
    }

    public Ctx context(Node node) {
        return contexts.get(node);
    }

    public Collection<Ctx> contexts() {
        return contexts.values();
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

        for (var decl : tree.rules) {
            collect(decl.rhs, Collections.emptySet(), true);
        }
    }

    void record(Node node, Set<Name> direct, boolean inherit) {
        if (node == null) return;
        var prev = contexts.get(node);
        if (prev == null) {
            contexts.put(node, new Ctx(direct, inherit));
        } else if (prev.inherit != inherit || !prev.direct.equals(direct)) {
            var merged = new LinkedHashSet<Name>(prev.direct);
            merged.addAll(direct);
            contexts.put(node, new Ctx(merged, prev.inherit || inherit));
        }
    }

    void collect(Node node, Set<Name> direct, boolean inherit) {
        if (node == null) return;
        record(node, direct, inherit);
        if (node.isName() || node.isEpsilon() || node instanceof Factored) return;
        if (node.isSequence()) {
            Set<Name> suffixFirst = new LinkedHashSet<>();
            boolean suffixNullable = true;
            var seq = node.asSequence();
            for (int i = seq.size() - 1; i >= 0; i--) {
                var ch = seq.get(i);
                var childDirect = new LinkedHashSet<Name>(suffixFirst);
                if (suffixNullable) childDirect.addAll(direct);
                collect(ch, childDirect, suffixNullable && inherit);
                var firstCh = FirstSet.tokens(ch, tree);
                boolean nullable = FirstSet.canBeEmpty(ch, tree);
                var nextFirst = new LinkedHashSet<Name>(firstCh);
                if (nullable) nextFirst.addAll(suffixFirst);
                suffixFirst = nextFirst;
                suffixNullable = nullable && suffixNullable;
            }
            return;
        }
        if (node.isOr()) {
            for (var ch : node.asOr()) {
                collect(ch, direct, inherit);
            }
            return;
        }
        if (node.isGroup()) {
            collect(node.asGroup().node, direct, inherit);
            return;
        }
        if (node.isRegex()) {
            var regex = node.asRegex();
            var childDirect = new LinkedHashSet<Name>(direct);
            if (!regex.isOptional()) {
                childDirect.addAll(FirstSet.tokens(regex.node, tree));
            }
            collect(regex.node, childDirect, inherit);
        }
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
