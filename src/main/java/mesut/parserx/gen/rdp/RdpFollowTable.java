package mesut.parserx.gen.rdp;

import mesut.parserx.nodes.Name;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

//assigns stable ids to distinct direct follow token sets emitted by the parser.
public class RdpFollowTable {
    public static class Entry {
        public final int id;
        public final Set<Name> tokens;

        Entry(int id, Set<Name> tokens) {
            this.id = id;
            this.tokens = tokens;
        }

        public int size() {
            return tokens.size();
        }
    }

    Map<Set<Name>, Entry> map = new LinkedHashMap<>();
    List<Entry> entries = new ArrayList<>();

    public Entry add(Set<Name> tokens) {
        if (tokens == null || tokens.isEmpty()) return null;
        var key = new LinkedHashSet<>(tokens);
        var existing = map.get(key);
        if (existing != null) return existing;
        var entry = new Entry(entries.size(), key);
        map.put(key, entry);
        entries.add(entry);
        return entry;
    }

    public Entry get(Set<Name> tokens) {
        if (tokens == null || tokens.isEmpty()) return null;
        return map.get(tokens);
    }

    public List<Entry> entries() {
        return entries;
    }
}
