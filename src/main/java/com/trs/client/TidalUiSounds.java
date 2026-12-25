package com.trs.client;

import com.trs.config.TrsSetConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import java.util.concurrent.ThreadLocalRandom;

final class TidalUiSounds {
    private static final SoundEvent[] COMMON_REDEEM = {SoundEvents.ITEM_PICKUP, SoundEvents.EXPERIENCE_ORB_PICKUP,
            SoundEvents.NOTE_BLOCK_HARP.value()};
    private static final SoundEvent[] RARE_REDEEM = {SoundEvents.NOTE_BLOCK_BELL.value(), SoundEvents.NOTE_BLOCK_CHIME.value(),
            SoundEvents.NOTE_BLOCK_IRON_XYLOPHONE.value()};
    private static final SoundEvent[] PAGE_TURNS = {SoundEvents.BOOK_PAGE_TURN, SoundEvents.CHISELED_BOOKSHELF_PICKUP};
    private TidalUiSounds() {}

    static void play(String id, float volume, float pitch) {
        play(BuiltInRegistries.SOUND_EVENT.get(new ResourceLocation(id)), volume, pitch);
    }

    static void drawTick(float progress) {
        play(SoundEvents.BAMBOO_WOOD_BUTTON_CLICK_ON, 0.15F, 1.25F - progress * 0.24F);
    }

    static void reveal(int level) {
        SoundEvent sound = level >= 4 ? SoundEvents.AMETHYST_BLOCK_RESONATE
                : level == 3 ? SoundEvents.NOTE_BLOCK_FLUTE.value() : SoundEvents.BOOK_PAGE_TURN;
        play(sound, 0.54F, 0.96F + 0.06F * level);
    }

    static void redeem(int level) {
        play(pick(level >= 4 ? RARE_REDEEM : COMMON_REDEEM), 0.38F, 0.94F + level * 0.06F);
    }

    static void turnPage(boolean forward) {
        play(pick(PAGE_TURNS), 0.39F, forward ? 1.10F : 0.95F);
    }

    static void selectLevel(int level) {
        play(SoundEvents.NOTE_BLOCK_XYLOPHONE.value(), 0.24F, 0.85F + 0.09F * (level - 1));
    }

    static void lock(boolean wasLocked) {
        play(wasLocked ? SoundEvents.CHAIN_HIT : SoundEvents.IRON_TRAPDOOR_CLOSE, 0.23F, wasLocked ? 1.28F : 1.18F);
    }

    static void settle(int amount, int hand) {
        SoundEvent sound = amount <= 0 ? SoundEvents.BARREL_CLOSE
                : hand >= 4 ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BELL.value();
        play(sound, 0.35F, 1.04F);
    }

    private static SoundEvent pick(SoundEvent[] sounds) {
        return sounds[ThreadLocalRandom.current().nextInt(sounds.length)];
    }

    static void turnOrb(int operation) {
        SoundEvent sound = switch (operation) {
            case 0 -> SoundEvents.BOTTLE_FILL;
            case 1 -> SoundEvents.BUBBLE_COLUMN_BUBBLE_POP;
            case 2 -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case 3 -> SoundEvents.BOTTLE_EMPTY;
            default -> SoundEvents.SPYGLASS_USE;
        };
        play(sound, 0.38F, 1.06F);
    }

    static void play(SoundEvent sound, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (sound == null || mc.player == null) return;
        float adjustedVolume = volume * TrsSetConfig.getFeedback().soundVolume();
        if (adjustedVolume <= 0.0F) return;
        float variation = 0.97F + ThreadLocalRandom.current().nextFloat() * 0.06F;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch * variation, adjustedVolume));
    }
}
