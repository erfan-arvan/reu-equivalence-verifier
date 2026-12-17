@Override
@Transactional
public void process(Object tuple) {
    currentList.add(tuple);
}
