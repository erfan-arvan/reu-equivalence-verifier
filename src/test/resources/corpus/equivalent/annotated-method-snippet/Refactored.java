// Hands the item to the unifier when the cache is full.
@Override
@SuppressWarnings("unchecked")
public void process(Object item) {
    if (cacheSize == numberOfBuckets - 1) {
        unifier.process(item);
    }
    currentList.add(item);
}
