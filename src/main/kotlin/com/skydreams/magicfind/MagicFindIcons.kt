package com.skydreams.magicfind

import com.google.common.collect.ImmutableMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import com.skydreams.tracking.TrackingRepository
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ResolvableProfile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Caches real in-game SkyBlock ItemStacks (including custom player-head skulls) scanned from menus/inventory,
 * and tags fallback ItemStacks with real Hypixel SkyBlock item IDs so resource packs (like FurfSky Reborn)
 * automatically skin icons without bundling any third-party pack assets.
 */
object MagicFindIcons {
    private val runtimeCache = ConcurrentHashMap<String, ItemStack>()
    private val fallbackCache = ConcurrentHashMap<String, ItemStack>()

    fun capture(key: String, stack: ItemStack) {
        if (stack.isEmpty) return
        // Never let a menu button (like Paper / Glass Pane) overwrite a shard's real player-head skull!
        if (key.startsWith("shard_") && !stack.`is`(Items.PLAYER_HEAD)) return
        val copy = stack.copy()
        copy.count = 1
        runtimeCache[key] = copy

        // If it's a custom SkyBlock player-head skull, persist its base64 texture so it survives restarts.
        val profileComp = stack.get(DataComponents.PROFILE) ?: return
        val textures = profileComp.partialProfile().properties().get("textures")
        val value = textures.firstOrNull()?.value() ?: return
        if (value.isNotBlank() && MagicFindProfile.data.cachedSkullTextures[key] != value) {
            MagicFindProfile.data.cachedSkullTextures[key] = value
        }
    }

    fun resolve(key: String, fallbackItem: Item, skyblockId: String? = null, itemModel: String? = null): ItemStack {
        // 1. Exact live-captured ItemStack from this session
        runtimeCache[key]?.let { return it }

        // 2. Reconstructed custom SkyBlock skull persisted from an earlier scan
        val savedTexture = MagicFindProfile.data.cachedSkullTextures[key]
        if (!savedTexture.isNullOrBlank()) {
            val skull = buildSkullFromTexture(key, savedTexture, skyblockId)
            runtimeCache[key] = skull
            return skull
        }

        // 3. Official Hypixel server resource-pack item_model (ONLY if loaded in client resourceManager!)
        if (!itemModel.isNullOrBlank()) {
            val modelStack = buildOfficialModelStack(fallbackItem, skyblockId, itemModel)
            if (modelStack != null) {
                return modelStack
            }
        }

        // 4. Pre-loaded official Hypixel SkyBlock skull texture from data/magic_find.json or data/tracking.json
        val defaultTexture = MagicFindRepository.current.defaultSkullTextures[key]
            ?: TrackingRepository.current.defaultSkullTextures[key]
        if (!defaultTexture.isNullOrBlank()) {
            val skull = buildSkullFromTexture("default:$key", defaultTexture, skyblockId)
            runtimeCache[key] = skull
            return skull
        }

        // 5. SkyBlock-ID-tagged fallback ItemStack (works with FurfSky Reborn / CIT packs automatically!)
        val fbKey = "$key:${skyblockId.orEmpty()}"
        return fallbackCache.computeIfAbsent(fbKey) {
            buildTaggedFallback(fallbackItem, skyblockId)
        }
    }

    fun clearRuntime() {
        runtimeCache.clear()
        fallbackCache.clear()
    }

    fun clearFallbacks() {
        fallbackCache.clear()
    }

    private fun buildOfficialModelStack(fallbackItem: Item, skyblockId: String?, itemModel: String): ItemStack? {
        val modelId = Identifier.tryParse(itemModel) ?: return null
        val checkId = Identifier.fromNamespaceAndPath(modelId.namespace, "items/${modelId.path}.json")
        val resourcePresent = try {
            Minecraft.getInstance().resourceManager.getResource(checkId).isPresent
        } catch (_: Exception) {
            false
        }
        if (!resourcePresent) return null

        val cacheKey = "model:$itemModel:${skyblockId.orEmpty()}"
        return fallbackCache.computeIfAbsent(cacheKey) {
            val stack = ItemStack(fallbackItem)
            stack.set(DataComponents.ITEM_MODEL, modelId)
            if (!skyblockId.isNullOrBlank()) {
                attachSkyBlockId(stack, skyblockId)
            }
            stack
        }
    }

    private fun buildSkullFromTexture(key: String, base64Texture: String, skyblockId: String?): ItemStack {
        val cleanBase64 = base64Texture.replace(Regex("\\s+"), "")
        val stack = ItemStack(Items.PLAYER_HEAD)
        val uuid = UUID.nameUUIDFromBytes("skydreams:$key".toByteArray(Charsets.UTF_8))
        val props = PropertyMap(ImmutableMultimap.of("textures", Property("textures", cleanBase64)))
        val gameProfile = GameProfile(uuid, "SkyDreamsIcon", props)
        stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(gameProfile))
        if (!skyblockId.isNullOrBlank()) {
            attachSkyBlockId(stack, skyblockId)
        }
        return stack
    }

    private fun buildTaggedFallback(item: Item, skyblockId: String?): ItemStack {
        val stack = ItemStack(item)
        if (!skyblockId.isNullOrBlank()) {
            attachSkyBlockId(stack, skyblockId)
        }
        return stack
    }

    private fun attachSkyBlockId(stack: ItemStack, skyblockId: String) {
        val tag = CompoundTag()
        tag.putString("id", skyblockId)
        val extra = CompoundTag()
        extra.putString("id", skyblockId)
        tag.put("ExtraAttributes", extra)
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag))
    }
}
