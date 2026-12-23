package mesut.parserx.gen;

import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Node;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

//common part of ll(LlItemSet) and lr(LrItemSet) item sets
public abstract class ItemSetBase<T extends ItemBase> {
    public Set<T> kernel = new HashSet<>();
    public List<T> all = new ArrayList<>();
    public int stateId;

    //symbol of a name or regex node
    public static Name sym(Node node) {
        return node.isName() ? node.asName() : node.asRegex().node.asName();
    }

    public void addItem(T item) {
        if (!all.contains(item)) {
            kernel.add(item);
            all.add(item);
            onItemAdded(item);
        }
    }

    public void addAll(List<T> list) {
        for (var it : list) {
            addItem(it);
        }
    }

    protected void onItemAdded(T item) {
    }

    //subclass items know how to print themselves
    protected String display(T item) {
        return item.toString();
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            sb.append(display(all.get(i)));
            if (i < all.size() - 1) {
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    public static <T extends ItemBase> void sort(List<T> list) {
        list.sort((i1, i2) -> {
            if (i1.rule.index == i2.rule.index) {
                return Integer.compare(i1.dotPos, i2.dotPos);
            }
            return Integer.compare(i1.rule.index, i2.rule.index);
        });
    }

    //find a set that has the same kernel as target
    public static <T extends ItemBase, S extends ItemSetBase<T>> S findSimilar(
            List<T> target, Iterable<S> candidates, BiPredicate<T, T> equality) {
        sort(target);
        for (var set : candidates) {
            if (target.size() != set.kernel.size()) continue;
            var other = new ArrayList<>(set.kernel);
            sort(other);
            boolean same = true;
            for (int i = 0; i < target.size(); i++) {
                if (!equality.test(target.get(i), other.get(i))) {
                    same = false;
                    break;
                }
            }
            if (same) return set;
        }
        return null;
    }

    @Override
    public int hashCode() {
        return stateId;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        var other = (ItemSetBase<?>) obj;
        return stateId == other.stateId;
    }
}
