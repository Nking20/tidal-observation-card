package com.trs.data;

import com.mojang.authlib.GameProfile;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.currency.CurrencyRef;
import com.trs.network.NetworkHandler;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Opt-in second-process check. Copy the previous disk-test playerdata into run-gametest/restart-fixture.dat
 * after the first server has shut down, then use -PtrsRestartProbe to require this check.
 */
@GameTestHolder("trs_restart")
@PrefixGameTestTemplate(false)
public class TidalRestartGameTest {
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void previousServerCheckpointRestoresInFreshJvm(GameTestHelper helper) throws Exception {
        Path fixture = Path.of("restart-fixture.dat");
        helper.assertTrue(Files.isRegularFile(fixture), "A previous-process restart fixture is required");
        var source = NbtIo.readCompressed(fixture.toFile());
        var uuid = source.getUUID("UUID");
        var server = helper.getLevel().getServer();
        Path target = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(uuid + ".dat");
        Files.createDirectories(target.getParent());
        Files.copy(fixture, target, StandardCopyOption.REPLACE_EXISTING);
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(uuid, "trs_restart"));
        CurrencyRef emerald = CurrencyRef.item(new ResourceLocation("minecraft", "emerald"));
        try {
            helper.assertTrue(server.getPlayerList().load(player) != null, "Actual previous-process playerdata must load");
            var restored = NetworkHandler.getOrCreateData(player);
            helper.assertTrue(restored.tideValue == 123 && restored.passiveObserveOnlineSeconds == 194,
                    "Restore tide and passive elapsed time across server processes");
            helper.assertTrue(restored.cards[0].state == CardData.State.WHITE && restored.cards[0].preserved
                    && restored.cards[0].revealedCount == 6 && restored.cards[0].buyPrice == 4
                    && emerald.equals(restored.cards[0].redeemCurrency), "Restore the frozen offer");
            helper.assertTrue(restored.pendingItems().size() == 1 && restored.pendingItems().get(0).getCount() == 130
                    && "keep".equals(restored.pendingItems().get(0).getTag().getString("test_marker")),
                    "Restore large queued item counts and native item tags");
            helper.assertTrue(restored.getPendingRefunds().getOrDefault(emerald, 0L) == 7L
                    && TidalCurrencyApi.totalBalance(player, emerald) == 9, "Restore refund and inventory funds");
            helper.succeed();
        } finally {
            NetworkHandler.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(player));
        }
    }
}
