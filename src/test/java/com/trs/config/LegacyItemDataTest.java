package com.trs.config;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LegacyItemDataTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        com.trs.test.NativeRegistryTestBootstrap.init();
    }

    @Test
    void editorSnbtWrapperPreservesExactNativeNbtTypes() throws Exception {
        CompoundTag original = TagParser.parseTag("{byteValue:3b,shortValue:7s,intValue:12,bytes:[B;1b,2b],ints:[I;3,4],nested:{name:\"example\"}}");
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("__trs_snbt", original.toString());
        ItemStack stack = new ItemStack(Items.STICK);
        assertTrue(LegacyItemData.apply(stack, "", wrapper.toString()));
        assertEquals(original, stack.getTag());
        assertTrue(stack.getTag().contains("byteValue", Tag.TAG_BYTE));
        assertTrue(stack.getTag().contains("shortValue", Tag.TAG_SHORT));
        assertTrue(stack.getTag().contains("bytes", Tag.TAG_BYTE_ARRAY));
    }

    @Test
    void unknownComponentRejectsWithoutChangingExistingStack() {
        ItemStack stack = new ItemStack(Items.STICK);
        stack.getOrCreateTag().putString("keep", "unchanged");
        CompoundTag before = stack.getTag().copy();
        assertFalse(LegacyItemData.apply(stack,
                "{\"minecraft:custom_name\":\"test\",\"minecraft:unknown_component\":1}", ""));
        assertEquals(before, stack.getTag());
    }

    @Test
    void advancedDefaultRewardDataBecomesNativeNbt() {
        ItemStack stack = new ItemStack(Items.IRON_PICKAXE);
        assertTrue(LegacyItemData.apply(stack, """
                {"minecraft:custom_name":{"text":"Tidal Pickaxe"},
                 "minecraft:enchantments":{"levels":{"minecraft:efficiency":4,"minecraft:unbreaking":3},"show_in_tooltip":true}}
                """, ""));
        assertEquals("Tidal Pickaxe", stack.getHoverName().getString());
        assertEquals(2, stack.getTag().getList("Enchantments", Tag.TAG_COMPOUND).size());
    }

    @Test
    void defaultPotionRetainsEffectAmplifierAndDuration() {
        ItemStack stack = new ItemStack(Items.POTION);
        assertTrue(LegacyItemData.apply(stack, """
                {"minecraft:potion_contents":{"custom_effects":[
                     {"id":"minecraft:strength","amplifier":3,"duration":1800,"show_particles":true,"show_icon":true}]}}
                """, ""));
        var effects = stack.getTag().getList("CustomPotionEffects", Tag.TAG_COMPOUND);
        assertEquals(1, effects.size());
        assertEquals(3, effects.getCompound(0).getByte("Amplifier"));
        assertEquals(1800, effects.getCompound(0).getInt("Duration"));
    }
}
