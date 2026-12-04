package demo;

import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class Lists {
    Lists() {
    }

    public static <T> void addAll(Iterator<? extends T> src, Collection<? super T> dest) {
        while (src.hasNext()) {
            dest.add(src.next());
        }
    }

    public <E extends Comparable<E>> E max(List<E> xs) {
        return Collections.max(xs);
    }

    int size(Map<String, List<Integer>> m) {
        return m.size();
    }
}
