package com.trs.compat;

import com.mojang.authlib.GameProfile;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.currency.CurrencyRef;
import com.trs.data.PaymentTransaction;
import com.trs.network.NetworkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

/** Optional integration tests against actual AE2/RS blocks, storage, and bound wireless items. */
@GameTestHolder("trs_compat")
@PrefixGameTestTemplate(false)
public final class WirelessPaymentGameTests {
    private static final CurrencyRef EMERALD = CurrencyRef.item(new ResourceLocation("minecraft", "emerald"));

    @GameTest(template = "wireless", timeoutTicks = 200)
    public static void ae2CarriedAndWirelessPayment(GameTestHelper helper) {
        Ae2Fixture.start(helper);
    }

    @GameTest(template = "wireless", timeoutTicks = 200)
    public static void rsCarriedAndWirelessPayment(GameTestHelper helper) {
        RsFixture.start(helper);
    }

    private static FakePlayer player(GameTestHelper helper, String name) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        BlockPos pos = helper.absolutePos(new BlockPos(2, 1, 2));
        player.moveTo(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 0, 0);
        player.getInventory().setItem(1, new ItemStack(Items.EMERALD, 2));
        return player;
    }

    private static void pay(GameTestHelper helper, FakePlayer player) {
        helper.assertTrue(TidalCurrencyApi.totalBalance(player, EMERALD) == 22,
                "Two carried and twenty wireless emeralds must be counted");
        try (PaymentTransaction payment = TidalCurrencyApi.withdrawItemPayment(player, EMERALD, 5)) {
            helper.assertTrue(payment != null, "A five-item transaction must use both sources");
            payment.commit();
        }
        helper.assertTrue(player.getInventory().getItem(1).isEmpty(), "Two carried emeralds must be debited");
        helper.assertTrue(TidalCurrencyApi.totalBalance(player, EMERALD) == 17, "Exactly three wireless emeralds must be debited");
    }

    private static final class Ae2Fixture {
        static void start(GameTestHelper helper) {
            var level = helper.getLevel();
            var wapPos = helper.absolutePos(new BlockPos(1, 1, 1));
            var energyPos = helper.absolutePos(new BlockPos(1, 1, 2));
            var drivePos = helper.absolutePos(new BlockPos(2, 1, 2));
            var wap = appeng.core.definitions.AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState();
            wap = appeng.api.orientation.IOrientationStrategy.get(wap).setOrientation(wap, Direction.NORTH, Direction.UP);
            level.setBlock(wapPos, wap, 3);
            level.setBlock(energyPos, appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
            level.setBlock(drivePos, appeng.core.definitions.AEBlocks.DRIVE.block().defaultBlockState(), 3);
            var drive = (appeng.blockentity.storage.DriveBlockEntity) level.getBlockEntity(drivePos);
            drive.getInternalInventory().setItemDirect(0, appeng.core.definitions.AEItems.ITEM_CELL_1K.stack());
            helper.runAfterDelay(80, () -> {
                var point = (appeng.blockentity.networking.WirelessAccessPointBlockEntity) level.getBlockEntity(wapPos);
                helper.assertTrue(point.isActive() && point.getGrid() != null, "Real AE2 wireless device must be active");
                var storage = point.getGrid().getStorageService().getInventory();
                var key = appeng.api.stacks.AEItemKey.of(Items.EMERALD);
                var source = appeng.api.networking.security.IActionSource.empty();
                helper.assertTrue(storage.insert(key, 20, appeng.api.config.Actionable.MODULATE, source) == 20,
                        "Real AE2 storage cell must accept twenty emeralds");
                FakePlayer player = player(helper, "trs_ae2_fixture");
                try {
                    var terminal = appeng.core.definitions.AEItems.WIRELESS_TERMINAL.stack();
                    var item = (appeng.items.tools.powered.WirelessTerminalItem) terminal.getItem();
                    item.injectAEPower(terminal, 10000, appeng.api.config.Actionable.MODULATE);
                    appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER.link(terminal, GlobalPos.of(level.dimension(), wapPos));
                    player.getInventory().setItem(0, terminal);
                    pay(helper, player);
                    helper.assertTrue(storage.extract(key, 100, appeng.api.config.Actionable.SIMULATE, source) == 17,
                            "AE2 physical storage confirms debit amount");
                    helper.succeed();
                } finally {
                    NetworkHandler.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(player));
                }
            });
        }
    }

    private static final class RsFixture {
        static void start(GameTestHelper helper) {
            var level = helper.getLevel();
            var controllerPos = helper.absolutePos(new BlockPos(1, 1, 1));
            var transmitterPos = helper.absolutePos(new BlockPos(1, 1, 2));
            var drivePos = helper.absolutePos(new BlockPos(2, 1, 1));
            level.setBlock(controllerPos, com.refinedmods.refinedstorage.RSBlocks.CREATIVE_CONTROLLER.get(DyeColor.LIGHT_BLUE).get().defaultBlockState(), 3);
            level.setBlock(transmitterPos, com.refinedmods.refinedstorage.RSBlocks.WIRELESS_TRANSMITTER.get(DyeColor.LIGHT_BLUE).get().defaultBlockState(), 3);
            level.setBlock(drivePos, com.refinedmods.refinedstorage.RSBlocks.DISK_DRIVE.get().defaultBlockState(), 3);
            helper.runAfterDelay(20, () -> {
                var drive = (com.refinedmods.refinedstorage.blockentity.DiskDriveBlockEntity) level.getBlockEntity(drivePos);
                var diskItem = com.refinedmods.refinedstorage.RSItems.ITEM_STORAGE_DISKS.get(com.refinedmods.refinedstorage.apiimpl.storage.ItemStorageType.ONE_K).get();
                FakePlayer installer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "trs_rs_disk"));
                ItemStack disk = new ItemStack(diskItem);
                installer.getInventory().setItem(0, disk);
                // RS assigns a new disk its real disk-manager UUID on the first inventory tick.
                diskItem.inventoryTick(disk, level, installer, 0, true);
                helper.assertTrue(diskItem.isValid(disk), "The physical disk must have an initialized RS storage record");
                helper.assertTrue(drive.getNode().getDisks().insertItem(0, disk, false).isEmpty(),
                        "A physical RS storage disk must be installed");
                installer.getInventory().setItem(0, ItemStack.EMPTY);
            });
            helper.runAfterDelay(80, () -> {
                var controller = (com.refinedmods.refinedstorage.blockentity.ControllerBlockEntity) level.getBlockEntity(controllerPos);
                var transmitter = (com.refinedmods.refinedstorage.blockentity.WirelessTransmitterBlockEntity) level.getBlockEntity(transmitterPos);
                var network = controller.getNetwork();
                helper.assertTrue(network != null && network.canRun() && transmitter.getNode().isActive(), "Real RS network must be active");
                var currency = new ItemStack(Items.EMERALD);
                helper.assertTrue(network.insertItem(currency, 20, com.refinedmods.refinedstorage.api.util.Action.PERFORM).isEmpty(), "Real RS disk must accept twenty emeralds");
                FakePlayer player = player(helper, "trs_rs_fixture");
                try {
                    ItemStack terminal = new ItemStack(com.refinedmods.refinedstorage.RSItems.CREATIVE_WIRELESS_GRID.get());
                    player.getInventory().setItem(0, terminal);
                    player.getInventory().selected = 0;
                    var hit = new BlockHitResult(Vec3.atCenterOf(controllerPos), Direction.UP, controllerPos, false);
                    helper.assertTrue(terminal.getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                            "Ordinary wireless grid interaction must bind it to the controller");
                    pay(helper, player);
                    helper.assertTrue(network.extractItem(currency, 100, com.refinedmods.refinedstorage.api.util.Action.SIMULATE).getCount() == 17,
                            "RS physical disk confirms debit amount");
                    helper.succeed();
                } finally {
                    NetworkHandler.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(player));
                }
            });
        }
    }
}
