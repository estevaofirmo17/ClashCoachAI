package br.com.clashcoachai

import kotlin.math.roundToInt

/** Estimates net drops in visible replay bar, not individual card identities. */
class ReplaySpendTracker {
    private var previous: Double? = null
    private var previousAt = 0L
    private var drop = 0.0
    private var lastDrop = 0L
    private val history = java.util.ArrayDeque<Int>()
    private var rate: Double? = null
    fun reset() { previous=null; previousAt=0; drop=0.0; lastDrop=0; history.clear(); rate=null }
    fun update(value: Double?, now: Long): String {
        val old=previous
        val dt=(now-previousAt)/1000.0
        if(value==null || old==null || dt !in 0.2..2.0) { drop=0.0; rate=null }
        else {
            val delta=value-old
            if(delta < -0.65) { drop += -delta; lastDrop=now }
            else if(drop>0 && now-lastDrop>=650) {
                history.addFirst(drop.roundToInt().coerceIn(1,10)); if(history.size>4) history.removeLast(); drop=0.0
            }
            if(delta>0.1 && delta<1.5 && value<9.8 && drop==0.0) {
                val r=delta/dt; rate=rate?.let { .75*it+.25*r } ?: r
            }
        }
        previous=value; previousAt=now
        val h=history.joinToString(" / ") { "−$it" }.ifEmpty { "—" }
        val r=rate?.let { String.format(java.util.Locale.US,"%.2f/s",it) } ?: "—"
        return "Gastos líquidos (~): $h\nRegeneração observada: $r"
    }
}
