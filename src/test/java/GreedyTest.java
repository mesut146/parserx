import common.Env;
import mesut.parserx.gen.transform.GreedyNormalizer;
import mesut.parserx.nodes.*;
import org.junit.Assert;
import org.junit.Test;

import java.util.*;

//checks that greedy normalization preserves the language of a grammar
//independent of the code generators
public class GreedyTest {

    @Test(timeout = 120000)
    public void greedyLanguages() throws Exception {
        checkSame("greedy/a.g", "E");
        checkSame("greedy/b.g", "E");
        checkSame("lldfa/len2.g", "E");
        checkSame("lldfa/greedy-loop.g", "E");
        checkSame("lldfa/greedy-loop.g", "F");
        checkSame("lldfa/greedy-loop.g", "A1");
        checkSame("lldfa/greedy-loop.g", "A2");
        checkSame("lldfa/greedy-loop2.g", "E");
        checkSame("lldfa/rr-loop-rec.g", "E");
        checkSame("model.g", "A");
    }

    void checkSame(String file, String start) throws Exception {
        Tree original = Env.tree(file);
        Tree normalized = Env.tree(file);
        new GreedyNormalizer(normalized).normalize();

        var before = new Bnf(original);
        var after = new Bnf(normalized);

        var alphabet = new TreeSet<String>();
        alphabet.addAll(before.reachableTerms(start));
        alphabet.addAll(after.reachableTerms(start));
        var chars = new ArrayList<>(alphabet);
        int maxLen = chars.size() <= 8 ? 5 : 4;

        int checked = 0;
        for (int len = 0; len <= maxLen; len++) {
            for (var input : strings(chars, len)) {
                var b1 = before.accepts(start, input);
                var b2 = after.accepts(start, input);
                Assert.assertEquals(file + " input " + input, b1, b2);
                checked++;
            }
        }
        System.out.println(file + ": " + checked + " strings, " + before.prods.size() + " -> " + after.prods.size() + " productions");
    }

    static List<List<String>> strings(List<String> alphabet, int len) {
        var res = new ArrayList<List<String>>();
        strings(alphabet, len, new ArrayList<>(), res);
        return res;
    }

    static void strings(List<String> alphabet, int len, List<String> cur, List<List<String>> res) {
        if (cur.size() == len) {
            res.add(new ArrayList<>(cur));
            return;
        }
        for (var ch : alphabet) {
            cur.add(ch);
            strings(alphabet, len, cur, res);
            cur.remove(cur.size() - 1);
        }
    }

    //ebnf to plain bnf + earley recognizer
    static class Bnf {
        List<Prod> prods = new ArrayList<>();
        Map<String, List<Integer>> byLhs = new HashMap<>();
        Set<String> nonterms = new HashSet<>();
        Set<String> terminals = new TreeSet<>();
        int helper = 0;

        static class Prod {
            String lhs;
            List<String> rhs;

            Prod(String lhs, List<String> rhs) {
                this.lhs = lhs;
                this.rhs = rhs;
            }
        }

        class Item {
            int prod, dot, origin;

            Item(int prod, int dot, int origin) {
                this.prod = prod;
                this.dot = dot;
                this.origin = origin;
            }

            @Override
            public boolean equals(Object o) {
                var other = (Item) o;
                return prod == other.prod && dot == other.dot && origin == other.origin;
            }

            @Override
            public int hashCode() {
                return Objects.hash(prod, dot, origin);
            }
        }

        Bnf(Tree tree) {
            for (var decl : tree.rules) {
                nonterms.add(decl.ref.name);
            }
            for (var decl : tree.rules) {
                for (var rhs : flatten(decl.rhs)) {
                    add(decl.ref.name, rhs);
                }
            }
        }

        void add(String lhs, List<String> rhs) {
            int id = prods.size();
            prods.add(new Prod(lhs, rhs));
            byLhs.computeIfAbsent(lhs, k -> new ArrayList<>()).add(id);
        }

        String helper() {
            var name = "__g" + helper++;
            nonterms.add(name);
            return name;
        }

        //alternatives of node, each a symbol list
        List<List<String>> flatten(Node node) {
            if (node.isName()) {
                var name = node.asName();
                if (name.isToken) terminals.add(name.name);
                return List.of(List.of(name.name));
            }
            if (node.isEpsilon()) {
                return List.of(List.of());
            }
            if (node.isSequence()) {
                var res = new ArrayList<List<String>>();
                res.add(new ArrayList<>());
                for (var ch : node.asSequence()) {
                    var next = new ArrayList<List<String>>();
                    for (var prefix : res) {
                        for (var alt : flatten(ch)) {
                            var list = new ArrayList<>(prefix);
                            list.addAll(alt);
                            next.add(list);
                        }
                    }
                    res = next;
                }
                return res;
            }
            if (node.isOr()) {
                var res = new ArrayList<List<String>>();
                for (var ch : node.asOr()) {
                    res.addAll(flatten(ch));
                }
                return res;
            }
            if (node.isGroup()) {
                return flatten(node.asGroup().node);
            }
            if (node.isRegex()) {
                var regex = node.asRegex();
                var inner = flatten(regex.node);
                var name = helper();
                if (regex.isOptional()) {
                    add(name, List.of());
                    for (var alt : inner) add(name, alt);
                } else if (regex.isStar()) {
                    add(name, List.of());
                    for (var alt : inner) {
                        var list = new ArrayList<>(alt);
                        list.add(name);
                        add(name, list);
                    }
                } else {
                    for (var alt : inner) {
                        add(name, alt);
                        var list = new ArrayList<>(alt);
                        list.add(name);
                        add(name, list);
                    }
                }
                return List.of(List.of(name));
            }
            throw new RuntimeException("unsupported node: " + node.getClass());
        }

        //terminals reachable from a nonterminal
        Set<String> reachableTerms(String start) {
            var res = new TreeSet<String>();
            var seen = new HashSet<String>();
            var queue = new ArrayDeque<String>();
            queue.add(start);
            seen.add(start);
            while (!queue.isEmpty()) {
                var nt = queue.poll();
                for (var p : byLhs.getOrDefault(nt, List.of())) {
                    for (var sym : prods.get(p).rhs) {
                        if (nonterms.contains(sym)) {
                            if (seen.add(sym)) queue.add(sym);
                        } else {
                            res.add(sym);
                        }
                    }
                }
            }
            return res;
        }

        boolean accepts(String start, List<String> input) {
            int n = input.size();
            var lists = new ArrayList<List<Item>>();
            var sets = new ArrayList<Set<Item>>();
            for (int i = 0; i <= n; i++) {
                lists.add(new ArrayList<>());
                sets.add(new HashSet<>());
            }
            for (var p : byLhs.getOrDefault(start, List.of())) {
                add(lists.get(0), sets.get(0), new Item(p, 0, 0));
            }
            for (int i = 0; i <= n; i++) {
                var list = lists.get(i);
                var set = sets.get(i);
                for (int k = 0; k < list.size(); k++) {
                    var item = list.get(k);
                    var prod = prods.get(item.prod);
                    if (item.dot < prod.rhs.size()) {
                        var sym = prod.rhs.get(item.dot);
                        if (nonterms.contains(sym)) {
                            for (var p : byLhs.getOrDefault(sym, List.of())) {
                                add(list, set, new Item(p, 0, i));
                            }
                        } else if (i < n && input.get(i).equals(sym)) {
                            add(lists.get(i + 1), sets.get(i + 1), new Item(item.prod, item.dot + 1, item.origin));
                        }
                    } else {
                        //complete
                        var originList = lists.get(item.origin);
                        for (int j = 0; j < originList.size(); j++) {
                            var other = originList.get(j);
                            var otherProd = prods.get(other.prod);
                            if (other.dot < otherProd.rhs.size() && otherProd.rhs.get(other.dot).equals(prod.lhs)) {
                                add(list, set, new Item(other.prod, other.dot + 1, other.origin));
                            }
                        }
                    }
                }
            }
            for (var item : sets.get(n)) {
                var prod = prods.get(item.prod);
                if (prod.lhs.equals(start) && item.dot == prod.rhs.size() && item.origin == 0) {
                    return true;
                }
            }
            return false;
        }

        static void add(List<Item> list, Set<Item> set, Item item) {
            if (set.add(item)) {
                list.add(item);
            }
        }
    }
}
