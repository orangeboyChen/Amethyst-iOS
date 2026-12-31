import com.nowcent.homelab.minecraftclient.performance.IngredientIndex;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import mezz.jei.api.search.ISearchStorage;
import mezz.jei.common.search.LuceneSearchStorageBuilder;

public class IngredientCheck {
    private static IdentityHashMap<String, Integer> matches(ISearchStorage<String> index, String query) {
        var found = new ArrayList<String>();
        if (query == null) index.getAllElements(found::addAll);
        else index.getSearchResults(query, found::addAll);
        var counts = new IdentityHashMap<String, Integer>();
        for (var entry : found) counts.merge(entry, 1, Integer::sum);
        return counts;
    }

    private static void compare(ISearchStorage<String> original, ISearchStorage<String> nativeIndex) {
        for (String query : new String[]{null, "", "orange", "Orange", "雪", "雪块", "🌨", "*", "?", "\\",
                "aaab", "nobody", "z边", "a\0b", "xyz", "bbbb"}) {
            var expected = matches(original, query);
            var actual = matches(nativeIndex, query);
            if (expected.size() != actual.size()) throw new AssertionError("count: " + query);
            expected.forEach((item, n) -> {
                if (!Objects.equals(actual.get(item), n)) throw new AssertionError("identity: " + query);
            });
        }
    }

    public static void main(String[] args) {
        System.load(args[0]);
        var ref = new LuceneSearchStorageBuilder<String>();
        var builder = Objects.requireNonNull(IngredientIndex.<String>builder());
        var a = new String("same");
        var b = new String("same");
        String[] keys = {"orange", "orange雪", "雪块 🌨", "?", "*", "\\", "aaaab", "xyz", "边", "a\0b", ""};
        for (int i = 0; i < 400; i++) {
            var value = i % 2 == 0 ? a : b;
            ref.put(keys[i % keys.length], value);
            builder.put(keys[i % keys.length], value);
        }
        var original = ref.build();
        var actual = builder.build();
        compare(original, actual);
        for (var storage : List.of(original, actual)) {
            storage.put("orange", a);
            storage.removeAll(List.of(a));
            storage.put("bbbb", b);
        }
        compare(original, actual);
        for (var storage : List.of(original, actual)) {
            storage.removeAll(List.of(b));
            storage.put("orange", a);
        }
        compare(original, actual);
        if (IngredientSearch.match(new char[1], new int[]{2}, 1, "", new int[1]) != -1)
            throw new AssertionError("out-of-range end");
        System.out.println("PASS JEI Lucene parity for aliases, Unicode, literal patterns, identity, updates and removals");
    }
}
