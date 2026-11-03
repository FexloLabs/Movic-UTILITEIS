package me.flashyreese.mods.sodiumextra.compat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BiPredicate;

/** Reverses only swaps whose two slots still match the recorded state. */
public final class BorrowedToolReturn<T> {
    public interface Inventory<T> { T get(int slot); void swap(int source,int destination); }
    public enum Result { WAITING, RESTORED, INVALIDATED }
    private record Change<T>(int source,int destination,T tool,T displaced) {}
    private final Deque<Change<T>> changes=new ArrayDeque<>();
    private long lastUsed;

    public void remember(int source,int destination,T tool,T displaced,long now) {
        changes.addLast(new Change<>(source,destination,tool,displaced)); lastUsed=now;
    }
    public boolean isEmpty() { return changes.isEmpty(); }
    public void clear() { changes.clear(); }
    public void markUsed(int selected,T current,BiPredicate<T,T> sameTool,long now) {
        for(var iterator=changes.descendingIterator();iterator.hasNext();) {
            Change<T> change=iterator.next();
            if(change.destination==selected) { if(sameTool.test(current,change.tool))lastUsed=now; return; }
        }
    }
    public Result step(long now,Inventory<T> inventory,BiPredicate<T,T> exact,BiPredicate<T,T> sameTool) {
        if(changes.isEmpty() || now-lastUsed<1_000_000_000L)return Result.WAITING;
        return restoreNext(inventory,exact,sameTool);
    }
    public Result restoreNext(Inventory<T> inventory,BiPredicate<T,T> exact,BiPredicate<T,T> sameTool) {
        if(changes.isEmpty())return Result.WAITING;
        Change<T> change=changes.getLast();
        if(!exact.test(inventory.get(change.source),change.displaced) || !sameTool.test(inventory.get(change.destination),change.tool)) {
            clear(); return Result.INVALIDATED;
        }
        inventory.swap(change.source,change.destination);
        if(!sameTool.test(inventory.get(change.source),change.tool) || !exact.test(inventory.get(change.destination),change.displaced)) {
            clear(); return Result.INVALIDATED;
        }
        changes.removeLast(); return Result.RESTORED;
    }
}
