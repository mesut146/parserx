package mesut.parserx.gen.transform;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.nodes.*;

import java.util.LinkedHashSet;
import java.util.Set;

public class FactorHelper {

    public static boolean hasCommon(Node a, Node b, Tree tree) {
        Set<Name> s1 = FirstSet.tokens(a, tree);
        Set<Name> s2 = FirstSet.tokens(b, tree);
        Set<Name> common = new LinkedHashSet<>(s1);
        common.retainAll(s2);
        return !common.isEmpty();
    }

    public static Name common(Set<Name> s1, Set<Name> s2, Tree tree) {
        Set<Name> common = new LinkedHashSet<>(s1);
        common.retainAll(s2);
        if (common.isEmpty()) return null;

        Name res = null;
        int max = 0;
        for (Name name : common) {
            if (name.isRule()) {
                //most token count wins
                int cur = FirstSet.tokens(name, tree).size();
                if (cur > max) {
                    res = name;
                    max = cur;
                }
            } else if (res == null) {
                res = name;
            }
        }
        return res;
    }


}
