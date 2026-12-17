/**
 * Hands the tuple to the unifier when the cache is full.
 *
 * @param tuple the tuple
 */
@Override
@SuppressWarnings("unchecked")
public void process(Object tuple) {
    if (cacheSize == numberOfBuckets - 1) {
        unifier.process(tuple);
    }
    currentList.add(tuple);
}
