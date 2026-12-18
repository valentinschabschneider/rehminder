package com.valentinschabschneider.rehminder.domain

/** How far around the phone matching stores are looked up. */
const val STORE_SEARCH_RADIUS_M = 3_000

/** Leaving a circle this big around where the stores were looked up means looking them up again. */
const val STORE_AREA_RADIUS_M = 1_500

/** At most this many stores are watched for each rule, the closest ones. */
const val STORES_PER_RULE = 20

/** Driving past a store doesn't count. The user has to stay this long. */
const val STORE_STAY_MS = 2 * 60 * 1000

enum class StoreKind { Chain, Type }

/** The kinds of stores the user can pick, as Google's place types. */
enum class StoreType(val googleType: String, val keywords: List<String>) {
    Supermarket("supermarket", listOf("supermarket", "supermarkt", "grocery", "lebensmittel")),
    Pharmacy("pharmacy", listOf("pharmacy", "apotheke", "chemist")),
    Drugstore("drugstore", listOf("drugstore", "drogerie")),
    Bakery("bakery", listOf("bakery", "bäckerei", "baeckerei", "bäcker", "baecker")),
    GasStation("gas_station", listOf("gas station", "petrol station", "tankstelle", "petrol", "gas")),
    HardwareStore("hardware_store", listOf("hardware store", "baumarkt", "hardware", "diy")),
    ;

    companion object {
        fun of(googleType: String) = entries.find { it.googleType == googleType }

        /** The types the user may mean while typing, such as "Super" or "Apoth". */
        fun matching(query: String): List<StoreType> {
            val typed = query.trim().lowercase()
            if (typed.length < 3) return emptyList()
            return entries.filter { type -> type.keywords.any { it.startsWith(typed) || typed == it } }
        }
    }
}

/**
 * "Any Billa" or "any supermarket": the reminder starts at whichever matching store the user stays at.
 * For a chain, [query] is the name as Google writes it. For a type, it is [StoreType.googleType].
 */
data class AnyStore(val kind: StoreKind, val query: String) {
    val type get() = if (kind == StoreKind.Type) StoreType.of(query) else null

    /** The same rule always gets the same key, also on other phones. */
    val key get() = "${kind.name.lowercase()}:${query.lowercase()}"

    /** For a chain, Google also suggests other stores, which don't count. */
    fun matches(storeName: String) = kind == StoreKind.Type || storeName.hasWords(query)

    companion object {
        fun chain(name: String) = AnyStore(StoreKind.Chain, name.trim().take(MAX_PLACE_NAME_LENGTH))
        fun type(type: StoreType) = AnyStore(StoreKind.Type, type.googleType)

        /**
         * The chain the user is typing, when the suggestions show several stores of it. Written as the first such
         * store writes it, so "billa" becomes "BILLA" when Google calls the stores that.
         */
        fun chainIn(query: String, storeNames: List<String>): AnyStore? {
            val typed = query.trim()
            if (typed.length < 2) return null
            val names = storeNames.filter { it.hasWords(typed) }
            if (names.size < 2) return null
            val first = names.first()
            val start = first.indexOf(typed, ignoreCase = true)
            return chain(first.substring(start, start + typed.length))
        }
    }
}

/** True when [words] stand on their own in the name: "BILLA PLUS" has "Billa", "Billardtempel" doesn't. */
private fun String.hasWords(words: String) =
    Regex("(^|[^\\p{L}\\p{N}])${Regex.escape(words.trim())}($|[^\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        .containsMatchIn(this)
