package br.com.clashcoachai

import android.content.Context

/** Replay-only allowlist: a card can create several different arena units.
 * This is a safety filter, not a classifier. Unknown cards stay unknown.
 */
object ReplayDeckContext {
    data class Card(val key: String, val name: String, val units: Set<String>)
    val ownDefault=setOf("firecracker","valkyrie","princess","fireball","arrows","goblin-barrel","goblin","tesla")
    private val extras=mapOf(
        "witch" to setOf("skeleton"), "night-witch" to setOf("bat"),
        "mother-witch" to setOf("hog"), "skeleton-king" to setOf("skeleton"),
        "skeleton-barrel" to setOf("skeleton"), "graveyard" to setOf("skeleton"),
        "tombstone" to setOf("skeleton"), "giant-skeleton" to emptySet(),
        "goblin-barrel" to setOf("goblin"), "goblin-curse" to setOf("goblin"),
        "goblin-drill" to setOf("goblin"), "goblin-hut" to setOf("spear-goblin","goblin"),
        "goblin-cage" to setOf("goblin-brawler"), "goblin-giant" to setOf("spear-goblin"),
        "barbarian-barrel" to setOf("barbarian"), "barbarian-hut" to setOf("barbarian"),
        "battle-ram" to setOf("barbarian"), "furnace" to setOf("fire-spirit"),
        "lava-hound" to setOf("lava-pup"), "golem" to setOf("golemite"),
        "elixir-golem-big" to setOf("elixir-golem-mid","elixir-golem-small"),
        "phoenix-big" to setOf("phoenix-egg","phoenix-small"), "royal-delivery" to setOf("royal-recruit"),
        "little-prince" to setOf("royal-guardian"), "suspicious-bush" to setOf("goblin"),
        "cannon-cart" to setOf("cannon")
    )
    private val groupCards=listOf(
        Card("skeleton-army","Exército de Esqueletos",setOf("skeleton")),
        Card("goblin-gang","Gangue de Goblins",setOf("goblin","spear-goblin")),
        Card("minion-horde","Horda de Servos",setOf("minion")),
        Card("three-musketeers","Três Mosqueteiras",setOf("musketeer")),
        Card("rascals","Patifes",setOf("rascal-boy","rascal-girl")),
        Card("mirror","Espelho",emptySet()),
        Card("other-unsupported","Outra carta / sem modelo",emptySet())
    )
    private val renamed=mapOf("goblin" to "Goblins", "archer" to "Arqueiras", "guard" to "Guardas",
        "skeleton" to "Esqueletos", "bat" to "Morcegos", "barbarian" to "Bárbaros",
        "minion" to "Servos", "spear-goblin" to "Goblins Lanceiros", "elite-barbarian" to "Bárbaros de Elite",
        "royal-hog" to "Porcos Reais", "royal-recruit" to "Recrutas Reais",
        "skeleton-dragon" to "Dragões Esqueleto", "zappy" to "Eletrocutadores",
        "wall-breaker" to "Destruidores de Muros", "valkyrie" to "Valquíria (incl. Heroína)",
        "lava-hound" to "Lava Hound", "phoenix-big" to "Fênix", "elixir-golem-big" to "Golem de Elixir",
        "firecracker" to "Pirotécnica (incl. evolução)")
    private val generated=setOf("hog","goblin-brawler","golemite","elixir-golem-mid","elixir-golem-small",
        "lava-pup","phoenix-egg","phoenix-small","rascal-boy","rascal-girl","royal-guardian")

    fun catalog(context: Context): List<Card> {
        val cards=context.assets.open("neural_labels.tsv").bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val p=line.split('\t')
                if(p.size!=3 || p[2]=="other" || p[0].endsWith("-evolution") || p[0] in generated) null
                else Card(p[0],renamed[p[0]] ?: p[1], (if(p[2]=="spell") emptySet() else setOf(p[0])) + extras[p[0]].orEmpty())
            }.toList()
        }
        return (cards+groupCards).sortedBy { java.text.Normalizer.normalize(it.name,java.text.Normalizer.Form.NFD).lowercase() }
    }

    fun allowed(catalog: List<Card>, selected: Set<String>): Set<String> =
        catalog.filter { it.key in selected }.flatMap { it.units }.toSet()
    fun base(modelLabel: String): String = modelLabel.removeSuffix("-evolution")
}
