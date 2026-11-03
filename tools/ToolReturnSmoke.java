package me.flashyreese.mods.sodiumextra.compat;

import java.util.*;
import java.util.function.BiPredicate;

public class ToolReturnSmoke {
    private record Stack(String item,int damage,int count) {}
    private static final BiPredicate<Stack,Stack> TOOL=(a,b)->a.item.equals(b.item)&&a.count==b.count;
    private static final Stack TORCH=new Stack("torch",0,64), PICK=new Stack("pick",0,1), AXE=new Stack("axe",0,1);
    private static class Inventory implements BorrowedToolReturn.Inventory<Stack> {
        final Map<Integer,Stack> slots=new HashMap<>(); int swaps;
        public Stack get(int slot){return slots.get(slot);}
        public void swap(int source,int destination){Stack old=slots.put(source,slots.get(destination));slots.put(destination,old);swaps++;}
    }
    public static void main(String[] args) {
        Inventory inventory=new Inventory();inventory.slots.put(4,TORCH);inventory.slots.put(12,PICK);
        BorrowedToolReturn<Stack> returns=new BorrowedToolReturn<>();
        inventory.swap(12,4);returns.remember(12,4,PICK,TORCH,0);
        check(returns.step(999_999_999L,inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.WAITING,"no early return");
        inventory.slots.put(4,new Stack("pick",3,1));
        returns.markUsed(4,inventory.get(4),TOOL,800_000_000L);
        check(returns.step(1_799_999_999L,inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.WAITING,"active use resets timer");
        check(returns.step(1_800_000_000L,inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.RESTORED,"return after full idle second");
        check(inventory.get(4).equals(TORCH)&&inventory.get(12).damage==3&&returns.isEmpty(),"restore original location preserving wear");

        inventory.swap(12,4);returns.remember(12,4,inventory.get(4),TORCH,2_000_000_000L);
        inventory.slots.put(12,new Stack("diamond",0,2));int swaps=inventory.swaps;
        check(returns.step(3_000_000_000L,inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.INVALIDATED,"manual source change cancels");
        check(inventory.swaps==swaps&&inventory.get(12).item.equals("diamond"),"manual items untouched");

        inventory=new Inventory();inventory.slots.put(4,TORCH);inventory.slots.put(12,PICK);inventory.slots.put(14,AXE);
        inventory.swap(12,4);returns.remember(12,4,PICK,TORCH,0);
        Stack usedPick=new Stack("pick",4,1);inventory.slots.put(4,usedPick);
        inventory.swap(14,4);returns.remember(14,4,AXE,usedPick,200_000_000L);
        inventory.slots.put(4,new Stack("axe",2,1));
        check(returns.step(1_200_000_000L,inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.RESTORED,"reverse latest replacement first");
        check(inventory.get(4).equals(usedPick)&&inventory.get(14).damage==2,"axe returns to its original slot");
        check(returns.step(1_250_000_000L,inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.RESTORED,"reverse first replacement next");
        check(inventory.get(4).equals(TORCH)&&inventory.get(12).equals(usedPick),"complete chain restores hand and tools");

        inventory.swap(12,4);returns.remember(12,4,usedPick,TORCH,0);inventory.slots.put(4,new Stack("sword",0,1));swaps=inventory.swaps;
        check(returns.step(1_000_000_000L,inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.INVALIDATED&&inventory.swaps==swaps,"manual tool replacement untouched");
        returns.remember(12,4,PICK,TORCH,0);returns.clear();check(returns.isEmpty(),"shutdown forgets deferred operations");
        inventory=new Inventory();inventory.slots.put(4,TORCH);inventory.slots.put(12,PICK);inventory.swap(12,4);returns.remember(12,4,PICK,TORCH,0);
        check(returns.restoreNext(inventory,Objects::equals,TOOL)==BorrowedToolReturn.Result.RESTORED&&returns.isEmpty(),"restore previous loan before selecting a different tool");
        System.out.println("PASS: one-second idle, use reset, durability, original slots, swap chains, manual inventory protection, shutdown");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
