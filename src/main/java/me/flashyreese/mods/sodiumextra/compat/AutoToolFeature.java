package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;

final class AutoToolFeature {
    private record BlockTarget(BlockPos position,BlockState state) {}
    private static long retryAfter;
    private static InventorySwapPlan plan;
    private static Object planPlayer;
    private static ItemStack expected = ItemStack.EMPTY;
    private static InventoryScreen opened;
    private static final BorrowedToolReturn<ItemStack> returns=new BorrowedToolReturn<>();
    private static Object returnWorld,returnPlayer;
    static boolean showInventory = true;
    private AutoToolFeature() {}

    static void tick(MinecraftClient client) {
        long now = System.nanoTime();
        if (plan != null) {
            Object currentBlock=client.world!=null && client.crosshairTarget instanceof BlockHitResult hit
                    ?new BlockTarget(hit.getBlockPos(),client.world.getBlockState(hit.getBlockPos())):null;
            if (!FeatureConfiguration.AUTO_TOOL.isEnabled() || client.player == null || client.player!=planPlayer || client.interactionManager == null
                    || !plan.valid(client.world,currentBlock,client.player.getInventory().getSelectedSlot(),
                        client.player.currentScreenHandler == client.player.playerScreenHandler && (opened!=null?client.currentScreen==opened:client.currentScreen==null),
                        client.player.currentScreenHandler.getCursorStack().isEmpty(),FriendsFeature.physicallyPressed(client,client.options.attackKey))) {
                cancelPending(client); retryAfter=now+250_000_000L; return;
            }
            if (!plan.ready(now)) return;
            if (ItemStack.areEqual(client.player.getInventory().getStack(plan.source()), expected)) {
                ItemStack displaced=client.player.getInventory().getStack(plan.destination()).copy();
                client.interactionManager.clickSlot(client.player.playerScreenHandler.syncId, plan.handlerSlot(), plan.destination(), SlotActionType.SWAP, client.player);
                returns.remember(plan.source(),plan.destination(),expected.copy(),displaced,now);
                returnWorld=client.world; returnPlayer=client.player;
            }
            cancelPending(client); retryAfter = now + 250_000_000L;
            return;
        }
        if(processReturn(client,now))return;
        if (!FeatureConfiguration.AUTO_TOOL.isEnabled() || now < retryAfter || client.player == null || client.world == null
                || client.interactionManager == null || client.currentScreen != null || client.player.isCreative()
                || client.player.isSpectator() || client.player.isUsingItem() || !client.options.attackKey.isPressed()
                || !(client.crosshairTarget instanceof BlockHitResult hit)
                || client.player.currentScreenHandler != client.player.playerScreenHandler
                || !client.player.currentScreenHandler.getCursorStack().isEmpty()) return;
        BlockState state = client.world.getBlockState(hit.getBlockPos());
        if (state.isAir() || state.getHardness(client.world, hit.getBlockPos()) < 0) return;
        var inventory = client.player.getInventory();
        int selected = inventory.getSelectedSlot();
        int best = selected;
        MiningToolRank score = rank(inventory.getStack(selected), state);
        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = inventory.getStack(slot);
            if (item.isEmpty() || item.isDamageable() && item.getMaxDamage() - item.getDamage() <= 1) continue;
            MiningToolRank candidate = rank(item, state);
            if (candidate.compareTo(score)>0) { score = candidate; best = slot; }
        }
        if (best == selected) return;
        // Finish the previous loan before taking a different tool, avoiding unbounded swap chains.
        if(!returns.isEmpty()) { performReturn(client,now,true); return; }
        plan = new InventorySwapPlan(best,selected,client.world,new BlockTarget(hit.getBlockPos().toImmutable(),state),now);
        planPlayer=client.player;
        expected = inventory.getStack(best).copy();
        if (showInventory) { opened = new InventoryScreen(client.player); client.setScreen(opened); }
    }

    private static MiningToolRank rank(ItemStack item, BlockState block) {
        return MiningToolRank.of(block.isToolRequired(),item.isSuitableFor(block),item.getMiningSpeedMultiplier(block));
    }

    static void cancel(MinecraftClient client) {
        cancelPending(client);
        forgetReturns();
    }

    private static void forgetReturns() { returns.clear(); returnWorld=null; returnPlayer=null; }

    private static boolean processReturn(MinecraftClient client,long now) {
        if(returns.isEmpty())return false;
        if(!FeatureConfiguration.AUTO_TOOL.isEnabled() || client.world!=returnWorld || client.player!=returnPlayer || client.player==null) {
            forgetReturns(); return false;
        }
        boolean using=client.currentScreen==null && (client.player.isUsingItem()
                || client.interactionManager!=null && client.interactionManager.isBreakingBlock()
                || client.crosshairTarget!=null && client.crosshairTarget.getType()!=net.minecraft.util.hit.HitResult.Type.MISS
                    && (client.options.attackKey.isPressed() || client.options.useKey.isPressed()));
        if(using)returns.markUsed(client.player.getInventory().getSelectedSlot(),client.player.getMainHandStack(),AutoToolFeature::sameTool,now);
        if(client.currentScreen!=null || client.interactionManager==null || client.player.currentScreenHandler!=client.player.playerScreenHandler
                || !client.player.currentScreenHandler.getCursorStack().isEmpty())return false;
        return performReturn(client,now,false);
    }

    private static boolean performReturn(MinecraftClient client,long now,boolean immediate) {
        try {
            BorrowedToolReturn.Inventory<ItemStack> inventory=new BorrowedToolReturn.Inventory<ItemStack>() {
                public ItemStack get(int slot) { return client.player.getInventory().getStack(slot); }
                public void swap(int source,int destination) {
                    client.interactionManager.clickSlot(client.player.playerScreenHandler.syncId,source<9?source+36:source,destination,SlotActionType.SWAP,client.player);
                }
            };
            var result=immediate?returns.restoreNext(inventory,ItemStack::areEqual,AutoToolFeature::sameTool)
                    :returns.step(now,inventory,ItemStack::areEqual,AutoToolFeature::sameTool);
            if(returns.isEmpty())forgetReturns();
            if(result!=BorrowedToolReturn.Result.WAITING) { retryAfter=now+(immediate && result==BorrowedToolReturn.Result.RESTORED?50_000_000L:250_000_000L); return true; }
        } catch(RuntimeException problem) {
            forgetReturns(); System.err.println("[Movic] AutoTool return cancelled: "+problem); return true;
        }
        return false;
    }

    private static boolean sameTool(ItemStack current,ItemStack original) {
        if(current.isEmpty() || original.isEmpty())return ItemStack.areEqual(current,original);
        if(!original.isDamageable())return ItemStack.areEqual(current,original);
        ItemStack normalized=current.copy(); normalized.setDamage(original.getDamage());
        return ItemStack.areEqual(normalized,original);
    }

    static void markUsed(MinecraftClient client) {
        if(client.player!=null && client.world==returnWorld && client.player==returnPlayer)
            returns.markUsed(client.player.getInventory().getSelectedSlot(),client.player.getMainHandStack(),AutoToolFeature::sameTool,System.nanoTime());
    }

    private static void cancelPending(MinecraftClient client) {
        if (opened != null && client.currentScreen == opened && client.player != null
                && client.player.currentScreenHandler.getCursorStack().isEmpty()) {
            client.player.closeHandledScreen();
            if(client.currentScreen==null) client.options.attackKey.setPressed(FriendsFeature.physicallyPressed(client,client.options.attackKey));
        }
        opened = null; plan = null; planPlayer=null; expected = ItemStack.EMPTY;
    }
}
