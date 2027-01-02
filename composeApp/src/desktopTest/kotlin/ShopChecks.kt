package net.lifeupapp.app

import kotlinx.serialization.json.*
import kotlinx.coroutines.runBlocking
import net.lifeupapp.app.ui.page.item.*

fun shopChecks() {
    val owned = net.lifeupapp.app.datasource.data.ShopItem.builder {
        setId(11)
        setOwnNumber(1)
        setStockNumber(-1)
    }
    val shop = ShopSection.SHOP
    val inventory = ShopSection.INVENTORY
    check(shop.trade(owned)?.buy == true && inventory.trade(owned)?.buy == false)
    val missing = owned.copy(ownNumber = 0)
    check(!inventory.includes(missing) && inventory.trade(missing) == null && shop.trade(missing)?.buy == true)
    val unlisted = owned.copy(unlist = true)
    val extra = unlisted.copy(id = 12)
    check(mergeCatalog(listOf(missing), listOf(owned, extra)) == listOf(owned, extra))
    check(mergeCatalog(listOf(owned), emptyList()) == listOf(owned))
    check(!shop.includes(unlisted) && shop.trade(unlisted) == null && inventory.trade(unlisted)?.buy == false)
    for (blocked in listOf(owned.copy(disablePurchase = true), owned.copy(stockNumber = 0), owned.copy(maxPurchaseNumber = 0))) {
        check(shop.trade(blocked) == null && inventory.trade(blocked)?.buy == false)
    }
    val unusable = owned.copy(disableUse = true)
    check(shop.trade(unusable)?.buy == true && inventory.trade(unusable) == null)
    check(ShopSection.entries.all { it.trade(owned.copy(id = null)) == null })
    val box = Effect(7, rewards = listOf(Reward(12, "3", "9"), Reward(12, "2", "0", true)))
    val originalXp = Effect(12, "-3", "8", true, listOf(99, 4, 99))
    val changedXp = originalXp.withSelectedSkills(setOf(4, 99, 5))
    check(changedXp == originalXp.copy(skills = listOf(99, 4, 99, 5)))
    check(changedXp.withSelectedSkills(setOf(4, 5)).skills == listOf(4L, 5L))
    val unchecked = originalXp.withSelectedSkills(setOf(4))
    check(unchecked.withSelectedSkills(setOf(4, 99), originalXp.skills) == originalXp)
    check(readEffects(JsonArray(listOf(changedXp.json()))) == listOf(changedXp))
    val effects = listOf(
        Effect(1), Effect(2), Effect(3), Effect(4, skills = listOf(5)), Effect(5, skills = listOf(8)),
        Effect(6, "3", target = 4), box, Effect(8, "60"), Effect(9, text = "lifeup://api/foo", webView = true),
        Effect(10), Effect(11, "-100", "50", true), Effect(12, "-3", "8", false, listOf(1, 4)),
        Effect(13, target = 2), Effect(14, target = 3), Effect(15, "-3", "10", target = 5),
        Effect(16, text = "ring.mp3", soundName = "铃声")
    )
    effects.forEach {
        check(it.valid)
        val payload = JsonArray(listOf(it.json()))
        check(readEffects(payload) == listOf(it))
        check(readEffects(JsonPrimitive(payload.toString())) == listOf(it))
    }
    check(!effects.validEffects())
    check(!listOf(box, Effect(6, target = 4)).validEffects())
    check(!box.copy(rewards = box.rewards + box.rewards.first()).valid)
    check(!Reward(1, "0").valid && !Reward(2, "1", "-1").valid)
    check(!box.copy(rewards = listOf(Reward(1, weight = "0"))).valid)
    check(!box.copy(rewards = listOf(Reward(1, weight = "2147483647"), Reward(2))).valid)
    check(box.copy(rewards = listOf(Reward(1, weight = "0", fixed = true))).valid)
    for (invalid in listOf("", " ", "-3", "invalid", "2147483648")) {
        val fixed = Reward(1, weight = invalid).withFixed(true)
        check(fixed.valid && fixed.fixed && fixed.weight == "0")
        check(Effect(7, rewards = listOf(fixed)).json()["info"] != null)
    }
    val weighted = Reward(1, weight = "17")
    check(weighted.withFixed(true).withFixed(false) == weighted)
    check(!Effect(12, skills = emptyList()).valid && !Effect(8, "0").valid)
    check(!Effect(11, "10", "1").valid && !Effect(15, "-2147483648", "1", target = 1).valid)
    check(!Effect(11, "-1", Long.MAX_VALUE.toString()).valid)
    check(!Effect(9, text = "bad link").valid && !Effect(16, text = "../bad").valid)
    check(readEffects(null) == null && readEffects(JsonPrimitive("[]")) == emptyList<Effect>())
    listOf("oops", """[{"type":88,"info":{}}]""", """[{"type":10,"info":{"extra":true}}]""").forEach {
        check(readEffects(JsonPrimitive(it)) == null)
    }
    val fromPhone = ItemDraft.read(buildJsonObject {
        put("item_id", 10)
        put("name", "Box")
        put("category_id", 4)
        put("price", 90)
        put("stock_number", -1)
        put("own_number", 2)
        put("effects", JsonArray(listOf(box.json())).toString())
        put("purchase_limit", """[{"limitType":0,"limitNumber":3}]""")
    })
    check(fromPhone.effects == listOf(box) && fromPhone.limits == mapOf(0 to "3"))
    val craft = listOf(Effect(6, "3", target = 4), Effect(2))
    val material = owned.copy(id = fromPhone.id, ownNumber = 7, effects = craft.map { it.json() })
    val preview = material.usePreview()
    check(preview.limit == 2 && preview.total(2) == 6L && preview.missing(3) == 2L)
    check(preview.total(Int.MAX_VALUE) == 6442450941L)
    check(inventory.trade(material.copy(ownNumber = 2)) == null)
    check(inventory.trade(material.copy(ownNumber = 3)) != null)
    check(shop.trade(material.copy(ownNumber = 2)) != null)
    runBlocking {
        val latest = fromPhone.copy(owned = "6", effects = craft)
        material.checkUse(2) { latest }
        owned.checkUse(1) { error("Legacy item should not require an effects query") }
        suspend fun review(update: ItemDraft): UsePreview {
            try {
                material.checkUse(2) { update }
                error("Expected review before use")
            } catch (e: ReviewUse) {
                return e.latest.usePreview()
            }
        }
        check(review(latest.copy(owned = "5")).missing(2) == 1L)
        check(review(latest.copy(owned = "0")).limit == 0)
        check(review(latest.copy(effects = listOf(Effect(1)))).limit == 0)
        check(review(latest.copy(effects = null)).effects == null)
        check(review(latest.copy(effects = listOf(Effect(6, "2", target = 4)))).limit == 3)
        check(review(latest.copy(effects = listOf(craft.first(), Effect(3)))).effects?.last()?.type == 3)
    }
    val edit = fromPhone.copy(price = "13")
    val described = fromPhone.copy(desc = "Existing")
    check(!fromPhone.valid(described) && fromPhone.valid(described, clearDesc = true))
    check(fromPhone.params(described).toMap() == mapOf("id" to "10", "clear_desc" to "true"))
    check(fromPhone.conflicts(described, described.copy(desc = "Updated")))
    val icon = java.io.File("icon.png")
    val sound = java.io.File("bell.wav")
    val media = described.copy(iconFile = icon, effects = listOf(Effect(16, text = sound.name, soundFile = sound)))
    val uploaded = media.params(described, mapOf(icon to "content://test/a.png", sound to "content://test/b.wav")).toMap()
    check(uploaded["set_icon"] == "content://test/a.png")
    val audioInfo = Json.parseToJsonElement(uploaded.getValue("effects")).jsonArray.single().jsonObject.getValue("info")
    check(audioInfo.jsonObject.value("uri") == "content://test/b.wav" && "file_name" !in audioInfo.jsonObject)
    check(edit.params(fromPhone).toMap() == mapOf("id" to "10", "set_price" to "13"))
    check(edit.conflicts(fromPhone, fromPhone.copy(price = "40")))
    check(!edit.conflicts(fromPhone, fromPhone.copy(owned = "3")))
    val clear = fromPhone.copy(effects = emptyList(), limits = emptyMap())
    check(clear.params(fromPhone).toMap() == mapOf("id" to "10", "effects" to "[]", "purchase_limit" to "null"))
    check(clear.conflicts(fromPhone, fromPhone.copy(effects = null)))
    check(!clear.valid(fromPhone.copy(effects = null)))
    val fresh = ItemDraft(category = 3)
    val add = fresh.copy(name = "A", price = "20", effects = listOf(box))
    check(add.valid(fresh) && add.params(fresh).toMap()["category"] == "3")
    check(!add.copy(price = "1000000").valid(fresh))
    check(!add.copy(stock = "100000").valid(fresh))
    check(!add.copy(owned = "-1").valid(fresh))
    check(transactionParams(9, true, 4).toMap()["purchase_quantity"] == "4")
    check(transactionParams(1, false, 3).toMap()["use_times"] == "3")
    val useFailures = (listOf(2, 7) + (8..16)).map { transactionResult(false, it) }
    check(useFailures.distinct().size == useFailures.size) { "Each phone use restriction needs a specific explanation" }
    check(transactionResult(false, 0) != transactionResult(false, 5))
    check(transactionResult(true, 0) != transactionResult(true, null))
}
