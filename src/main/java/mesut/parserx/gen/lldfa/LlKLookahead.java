package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.*;

import java.util.*;

//bounded LL(k) lookahead over token sequences.
//sequences are padded with EOF to exactly k tokens when queried.
public class LlKLookahead {
    public static final class Seq {
        private final Name[] tokens;

        public Seq(Name... tokens) {
            this.tokens = tokens;
        }

        public static Seq of(List<Name> list) {
            return new Seq(list.toArray(new Name[0]));
        }

        public int length() {
            return tokens.length;
        }

        public Name token(int index) {
            return tokens[index];
        }

        public boolean isEmpty() {
            return tokens.length == 0;
        }

        Seq prefix(int k) {
            if (tokens.length <= k) return this;
            return new Seq(Arrays.copyOf(tokens, k));
        }

        Seq padEof(int k) {
            if (tokens.length >= k) return prefix(k);
            var res = Arrays.copyOf(tokens, k);
            for (int i = tokens.length; i < k; i++) {
                res[i] = ParserUtils.EOF;
            }
            return new Seq(res);
        }

        Seq concat(Seq other, int max) {
            if (tokens.length >= max) return prefix(max);
            int limit = Math.min(max, tokens.length + other.tokens.length);
            var res = new Name[limit];
            System.arraycopy(tokens, 0, res, 0, tokens.length);
            int remain = limit - tokens.length;
            System.arraycopy(other.tokens, 0, res, tokens.length, remain);
            return new Seq(res);
        }

        @Override
        public boolean equals(Object o) {
            return this == o || o instanceof Seq && Arrays.equals(tokens, ((Seq) o).tokens);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(tokens);
        }

        @Override
        public String toString() {
            return Arrays.toString(tokens);
        }
    }

    public static class RuleChoice {
        public final int k;
        public final List<Set<Seq>> alternatives;

        RuleChoice(int k, List<Set<Seq>> alternatives) {
            this.k = k;
            this.alternatives = alternatives;
        }
    }

    static final int MAX_SEQS = 20000;
    static final int MAX_FOLLOW_ITER = 10000;

    final Tree tree;
    final int maxK;
    boolean overflow;
    final Map<Name, Set<Seq>> firstRules = new LinkedHashMap<>();
    final Map<Name, Set<Seq>> followRules = new LinkedHashMap<>();
    final Map<Node, Set<Seq>> firstCache = new IdentityHashMap<>();
    final Map<Node, Set<Seq>> starCache = new IdentityHashMap<>();
    final Set<Seq> emptySet = new LinkedHashSet<>(Collections.singleton(new Seq()));
    final Set<Seq> eofSet = new LinkedHashSet<>(Collections.singleton(new Seq(ParserUtils.EOF)));

    public LlKLookahead(Tree tree, int maxK) {
        this.tree = tree;
        this.maxK = Math.max(1, maxK);
        for (var decl : tree.rules) {
            firstRules.put(decl.ref, new LinkedHashSet<>());
            followRules.put(decl.ref, new LinkedHashSet<>());
        }
        solveFirst();
        if (!overflow) {
            solveFollow();
        }
    }

    public boolean usable() {
        return !overflow;
    }

    public int maxK() {
        return maxK;
    }

    public boolean hasRule(Name rule) {
        return followRules.containsKey(rule);
    }

    void overflow() {
        overflow = true;
    }

    boolean addSeq(Set<Seq> target, Seq seq) {
        if (target.contains(seq)) return false;
        if (target.size() >= MAX_SEQS) {
            overflow();
            return false;
        }
        target.add(seq);
        return true;
    }

    boolean addAll(Set<Seq> target, Collection<Seq> src) {
        boolean changed = false;
        for (var seq : src) {
            changed |= addSeq(target, seq);
            if (overflow) return changed;
        }
        return changed;
    }

    Set<Seq> concatSets(Set<Seq> left, Set<Seq> right) {
        var res = new LinkedHashSet<Seq>();
        for (var a : left) {
            if (a.length() >= maxK) {
                addSeq(res, a.prefix(maxK));
                continue;
            }
            for (var b : right) {
                addSeq(res, a.concat(b, maxK));
                if (overflow) return res;
            }
        }
        return res;
    }

    Set<Seq> closure(Set<Seq> set) {
        var res = new LinkedHashSet<Seq>();
        addSeq(res, new Seq());
        boolean changed;
        do {
            changed = false;
            var snapshot = new ArrayList<>(res);
            for (var prefix : snapshot) {
                for (var item : set) {
                    if (item.isEmpty()) continue;
                    changed |= addSeq(res, prefix.concat(item, maxK));
                    if (overflow) return res;
                }
            }
        } while (changed && !overflow);
        return res;
    }

    Set<Seq> evalFirst(Node node, Map<Name, Set<Seq>> rules, Map<Node, Set<Seq>> cache) {
        if (node == null || node.isEpsilon() || node instanceof Factored) return emptySet;
        if (node.isName()) {
            var name = node.asName();
            if (name.isToken) return singleton(name);
            return rules.getOrDefault(name, Collections.emptySet());
        }
        var cached = cache.get(node);
        if (cached != null) return cached;
        Set<Seq> res;
        if (node.isSequence()) {
            res = emptySet;
            for (var ch : node.asSequence()) {
                res = concatSets(res, evalFirst(ch, rules, cache));
                if (overflow) break;
            }
        } else if (node.isOr()) {
            res = new LinkedHashSet<>();
            for (var ch : node.asOr()) {
                addAll(res, evalFirst(ch, rules, cache));
                if (overflow) break;
            }
        } else if (node.isGroup()) {
            res = evalFirst(node.asGroup().node, rules, cache);
        } else if (node.isRegex()) {
            var regex = node.asRegex();
            var inner = evalFirst(regex.node, rules, cache);
            if (regex.isOptional()) {
                res = new LinkedHashSet<>(inner);
                addSeq(res, new Seq());
            } else {
                var star = closure(inner);
                if (regex.isStar()) {
                    res = star;
                } else {
                    boolean innerEmpty = inner.stream().anyMatch(Seq::isEmpty);
                    res = new LinkedHashSet<>(star);
                    if (!innerEmpty) res.remove(new Seq());
                }
            }
        } else {
            res = emptySet;
        }
        cache.put(node, res);
        return res;
    }

    Set<Seq> singleton(Name name) {
        var res = new LinkedHashSet<Seq>();
        res.add(new Seq(name));
        return res;
    }

    void solveFirst() {
        for (var decl : tree.rules) {
            firstRules.putIfAbsent(decl.ref, new LinkedHashSet<>());
        }
        boolean changed;
        do {
            changed = false;
            var cache = new IdentityHashMap<Node, Set<Seq>>();
            for (var decl : tree.rules) {
                var computed = evalFirst(decl.rhs, firstRules, cache);
                changed |= addAll(firstRules.get(decl.ref), computed);
                if (overflow) return;
            }
        } while (changed && !overflow);
    }

    public Set<Seq> first(Node node) {
        if (overflow) return null;
        var cached = firstCache.get(node);
        if (cached != null) return cached;
        var res = evalFirst(node, firstRules, firstCache);
        firstCache.put(node, res);
        return res;
    }

    Set<Seq> firstOfNodes(List<Node> nodes) {
        if (overflow) return null;
        Set<Seq> res = emptySet;
        for (var node : nodes) {
            if (overflow) return null;
            res = concatSets(res, first(node));
        }
        return res;
    }

    Set<Seq> prependSet(Set<Seq> left, Set<Seq> right) {
        var res = new LinkedHashSet<Seq>();
        for (var a : left) {
            if (a.length() >= maxK) {
                addSeq(res, a.prefix(maxK));
                continue;
            }
            for (var b : right) {
                addSeq(res, a.concat(b, maxK));
                if (overflow) return res;
            }
        }
        return res;
    }

    Set<Seq> starFirst(Node inner) {
        var cached = starCache.get(inner);
        if (cached != null) return cached;
        var res = closure(first(inner));
        starCache.put(inner, res);
        return res;
    }

    void collectFollow(Node node, Set<Seq> after, Map<Name, Set<Seq>> additions) {
        if (node == null || node.isEpsilon() || node instanceof Factored) return;
        if (node.isName()) {
            var name = node.asName();
            if (!name.isToken) {
                additions.computeIfAbsent(name, k -> new LinkedHashSet<>()).addAll(after);
            }
            return;
        }
        if (node.isSequence()) {
            var seq = node.asSequence();
            Set<Seq> cur = new LinkedHashSet<>(after);
            for (int i = seq.size() - 1; i >= 0; i--) {
                var ch = seq.get(i);
                collectFollow(ch, cur, additions);
                cur = prependSet(first(ch), cur);
                if (overflow) return;
            }
            return;
        }
        if (node.isOr()) {
            for (var ch : node.asOr()) {
                collectFollow(ch, after, additions);
                if (overflow) return;
            }
            return;
        }
        if (node.isGroup()) {
            collectFollow(node.asGroup().node, after, additions);
            return;
        }
        if (node.isRegex()) {
            var regex = node.asRegex();
            if (regex.isOptional()) {
                collectFollow(regex.node, after, additions);
            } else {
                var innerAfter = prependSet(starFirst(regex.node), after);
                collectFollow(regex.node, innerAfter, additions);
            }
        }
    }

    void solveFollow() {
        for (var set : followRules.values()) {
            set.addAll(eofSet);
        }
        boolean changed;
        int iter = 0;
        do {
            var additions = new LinkedHashMap<Name, Set<Seq>>();
            for (var decl : tree.rules) {
                var after = followRules.get(decl.ref);
                collectFollow(decl.rhs, after, additions);
                if (overflow) return;
            }
            changed = false;
            for (var entry : additions.entrySet()) {
                changed |= addAll(followRules.get(entry.getKey()), entry.getValue());
                if (overflow) return;
            }
            if (++iter > MAX_FOLLOW_ITER) {
                overflow();
                return;
            }
        } while (changed && !overflow);
    }

    Set<Seq> combineFollow(Set<Seq> first, Name rule, int k) {
        var follow = followRules.get(rule);
        if (follow == null || follow.isEmpty()) follow = eofSet;
        var res = new LinkedHashSet<Seq>();
        for (var s : first) {
            if (s.length() >= k) {
                addSeq(res, s.prefix(k).padEof(k));
                if (overflow) return null;
                continue;
            }
            for (var f : follow) {
                addSeq(res, s.concat(f, maxK).prefix(k).padEof(k));
                if (overflow) return null;
            }
        }
        return res;
    }

    public Set<Seq> lookahead(Node node, Name rule, int k) {
        if (overflow || k < 1 || k > maxK) return null;
        var first = first(node);
        if (first == null) return null;
        return combineFollow(first, rule, k);
    }

    public Set<Seq> lookahead(List<Node> nodes, Name rule, int k) {
        if (overflow || k < 1 || k > maxK) return null;
        var first = firstOfNodes(nodes);
        if (first == null) return null;
        return combineFollow(first, rule, k);
    }

    public static boolean disjoint(Set<Seq> a, Set<Seq> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        for (var seq : a) {
            if (b.contains(seq)) return false;
        }
        return true;
    }

    public static boolean hasEofPadding(Set<Seq> seqs) {
        if (seqs == null) return false;
        for (var seq : seqs) {
            if (seq.length() > 0 && ParserUtils.isEof(seq.token(seq.length() - 1))) {
                return true;
            }
        }
        return false;
    }

    public static class LoopChoice {
        public final int k;
        public final Set<Seq> cont;
        public final Set<Seq> stop;

        LoopChoice(int k, Set<Seq> cont, Set<Seq> stop) {
            this.k = k;
            this.cont = cont;
            this.stop = stop;
        }
    }

    //find the smallest lookahead where continuing a greedy loop is disjoint
    //from exiting it and parsing the rest of the sequence.
    public LoopChoice loopChoice(Name rule, Node body, List<Node> rest) {
        if (overflow) return null;
        var contNodes = new ArrayList<Node>();
        contNodes.add(body);
        contNodes.addAll(rest);
        for (int k = 2; k <= maxK; k++) {
            var cont = lookahead(contNodes, rule, k);
            var stop = lookahead(rest, rule, k);
            if (disjoint(cont, stop)) return new LoopChoice(k, cont, stop);
        }
        return null;
    }

    //find the smallest k>=2 where top-level alternatives have disjoint lookahead.
    public RuleChoice ruleChoice(RuleDecl decl) {
        if (overflow || decl.rhs == null || !decl.rhs.isOr()) return null;
        var alts = decl.rhs.asOr();
        if (alts.size() < 2) return null;
        for (var alt : alts) {
            if (alt.isEpsilon()) return null;
        }
        for (int k = 2; k <= maxK; k++) {
            var sets = new ArrayList<Set<Seq>>();
            boolean ok = true;
            for (var alt : alts) {
                var set = lookahead(alt, decl.ref, k);
                if (set == null || set.isEmpty()) {
                    ok = false;
                    break;
                }
                sets.add(set);
            }
            if (!ok) continue;
            boolean disjoint = true;
            for (int i = 0; i < sets.size() && disjoint; i++) {
                for (int j = i + 1; j < sets.size(); j++) {
                    if (!disjoint(sets.get(i), sets.get(j))) {
                        disjoint = false;
                        break;
                    }
                }
            }
            if (disjoint) return new RuleChoice(k, sets);
        }
        return null;
    }
}
