package br.com.clashcoachai

import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.SeekBar
import kotlin.math.abs
import android.view.WindowManager
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.os.HandlerThread
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class CaptureOverlayService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
        private const val CHANNEL_ID = "clash_coach_capture"
        private const val NOTIFICATION_ID = 42
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var overlay: TextView? = null
    private var summary: TextView? = null
    private var selectedTab = 0
    private var tabText = arrayOf("Aguardando captura", "Aguardando captura", "Aguardando captura")
    private var refreshPanel: (() -> Unit)? = null
    @Volatile private var neuralActive=false
    @Volatile private var neuralEpoch=0
    private val neuralBusy=AtomicBoolean(false)
    private val neuralExecutor=java.util.concurrent.Executors.newSingleThreadExecutor()
    private var neuralLastScheduled=0L
    private var neuralScheduleEpoch=-1
    private var neuralSeenEpoch=-1
    private var neuralDetector: NeuralArenaDetector?=null
    private val neuralTracks=NeuralTracks()
    private var neuralText="Aguardando..."
    private var neuralResultAt=0L
    private var neuralZoom=0
    private val replayCards by lazy { ReplayDeckContext.catalog(this) }
    @Volatile private var ownDeck: Set<String> = ReplayDeckContext.ownDefault
    @Volatile private var rivalDeck: Set<String> = emptySet()
    private fun updateDeckContext() {
        neuralEpoch++
        neuralResultAt=0L
        neuralText="Aguardando análise..."
        refreshPanel?.invoke()
    }
    private fun selectReplayDeck(own: Boolean) {
        val cards=replayCards
        val selected=(if(own) ownDeck else rivalDeck).toMutableSet()
        val title=if(own) "Seu deck" else "Deck do rival"
        val dialog=AlertDialog.Builder(this)
            .setTitle("$title · ${selected.size}/8")
            .setMultiChoiceItems(cards.map { it.name }.toTypedArray(),cards.map { it.key in selected }.toBooleanArray()) { d, index, checked ->
                val key=cards[index].key
                if(checked && selected.size>=8 && key !in selected) {
                    (d as AlertDialog).listView.setItemChecked(index,false)
                } else if(checked) selected.add(key) else selected.remove(key)
                (d as AlertDialog).setTitle("$title · ${selected.size}/8")
            }
            .setPositiveButton("Salvar") { _,_ ->
                if(own) {
                    ownDeck=selected.toSet()
                    getSharedPreferences("replay_deck_context",MODE_PRIVATE).edit().putStringSet("own",ownDeck).apply()
                } else rivalDeck=selected.toSet()
                updateDeckContext()
            }
            .setNegativeButton("Cancelar",null)
            .create()
        showTroopDialog(dialog)
    }
    @Volatile private var troopActive = false
    @Volatile private var troopEpoch = 0
    @Volatile private var troopRefs: List<TroopRecognition.Template> = emptyList()
    @Volatile private var troopNames: List<String> = TroopRecognition.NAMES.toList()
    private var troopBatchIndex = 0
    private var activeTroopDialog: AlertDialog? = null
    private var troopTraining = false
    private var troopLatest: TroopRecognition.Scene? = null
    private var troopLatestAt = 0L
    private var lastTroopScan = 0L
    private var lastTroopEpoch = -1
    private var troopText = "Aguardando a arena"
    private var troopView: TroopCalibrationView? = null

    private fun normalizedTroopName(name: String): String =
        java.text.Normalizer.normalize(name.trim(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ")
            .lowercase(java.util.Locale.ROOT)

    private fun loadTroopCatalog() {
        val prefs = getSharedPreferences("troop_visual_refs_v1", MODE_PRIVATE)
        val defaults = TroopRecognition.NAMES.toList()
        val savedNames = runCatching {
            val arr = org.json.JSONArray(prefs.getString("names", "[]") ?: "[]")
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
        // Do not reorder IDs; old references 0-4 keep exactly their old names.
        troopNames = if (savedNames.size in 5..TroopRecognition.MAX_LABELS &&
            savedNames.take(5) == defaults.take(5) && savedNames.all { it.isNotBlank() && it.length<=60 }) {
            savedNames
        } else defaults
        if(savedNames != troopNames) {
            val encoded=org.json.JSONArray()
            troopNames.forEach { encoded.put(it) }
            prefs.edit().putString("names",encoded.toString()).apply()
        }
        troopRefs = prefs.getString("templates", "").orEmpty().split("|").mapNotNull {
            runCatching { TroopRecognition.Template.decode(it) }.getOrNull()
        }.filter { it.label in troopNames.indices }
            .groupBy { it.label }.values.flatMap { it.takeLast(2) }
    }

    private fun registerTroop(name: String): Int? {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || clean.length>60) return null
        val existing = troopNames.indexOfFirst { normalizedTroopName(it)==normalizedTroopName(clean) }
        if(existing>=0) return existing
        if(troopNames.size>=TroopRecognition.MAX_LABELS) return null
        val updated = troopNames + clean
        val encoded = org.json.JSONArray()
        updated.forEach { encoded.put(it) }
        // Save the catalog before saving any reference that points to a new ID.
        if(!getSharedPreferences("troop_visual_refs_v1", MODE_PRIVATE).edit()
                .putString("names", encoded.toString()).commit()) return null
        troopNames = updated
        return updated.lastIndex
    }

    private fun showTroopDialog(dialog: AlertDialog): Boolean {
        activeTroopDialog?.dismiss()
        return runCatching {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            dialog.setOnDismissListener { if(activeTroopDialog === dialog) activeTroopDialog=null }
            dialog.show()
            activeTroopDialog=dialog
            true
        }.getOrElse { false }
    }

    private fun saveTroopRefs(refs: List<TroopRecognition.Template>) {
        troopRefs = refs.toList()
        getSharedPreferences("troop_visual_refs_v1", MODE_PRIVATE).edit()
            .putString("templates", refs.joinToString("|") { it.encode() }).apply()
    }

    private fun troopReport(scene: TroopRecognition.Scene, refs: List<TroopRecognition.Template>): String {
        if (refs.isEmpty()) return "Tropas: sem referências.\nAprenda uma tropa primeiro."
        // Keep the analysis bounded as the user's library grows. Both samples
        // of a given label are evaluated together, with rotating groups.
        val batches=refs.groupBy { it.label }.values.toList().chunked(8)
        val index=troopBatchIndex % batches.size
        troopBatchIndex=(index+1)%batches.size
        val hits = TroopRecognition.scan(scene, batches[index].flatten())
        val batchText=if(batches.size>1) "Lote ${index+1}/${batches.size}\n" else ""
        if (hits.isEmpty()) return batchText+"Nenhuma semelhança forte\nneste grupo de refs."
        val names=troopNames
        return batchText+hits.take(4).joinToString("\n") { hit ->
            val area = (if (hit.y < scene.height/2) "Sup." else "Inf.") +
                (if (hit.x < scene.width/2) " E" else " D")
            "${names.getOrElse(hit.label) { "Tropa ${hit.label+1}" }} · $area · ${hit.similarity}%"
        }
    }
    private var windowManager: WindowManager? = null
    private val matcher by lazy { CardMatcher(this) }
    private val worker = HandlerThread("CardAnalysis")
    private var arenaMap: ArenaMapView? = null
    private var panelRoot: LinearLayout? = null
    private var latest: List<IntArray> = emptyList()
    private var latestAt = 0L
    private val previews = mutableListOf<ImageView>()
    private var frozenPreview: ImageView? = null
    private var geometryChangedAt = 0L
    private var slot = 0
    private var card = 0
    private var frozen: IntArray? = null
    @Volatile private var learning = false
    private val lastKnown = arrayOfNulls<String>(4)
    private val lastKnownAt = LongArray(4)
    private var latestImages: List<Bitmap> = emptyList()
    private var controls: View? = null
    private var status: TextView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val processing = AtomicBoolean(false)
    private val arena = ArenaActivityAnalyzer()
    private val opponent = OpponentElixir()
    private val spendTracker = ReplaySpendTracker()
    @Volatile private var replayGeneration = 0
    private var seenReplayGeneration = -1
    @Volatile private var replayMode = false
    @Volatile private var panelBounds: android.graphics.Rect? = null
    private var analyzedFrames = 0
    private var lastUiUpdate = 0L
    private var lastFrameProcessTime = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ownDeck=getSharedPreferences("replay_deck_context",MODE_PRIVATE)
            .getStringSet("own",ReplayDeckContext.ownDefault)?.toSet() ?: ReplayDeckContext.ownDefault
        rivalDeck=emptySet()

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, mainHandler)
        worker.start()
        startCapture()
        showOverlay()
        return START_NOT_STICKY
    }

    private fun scheduleNeural(bitmap: Bitmap) {
        if(!neuralActive || !replayMode || learning || !NeuralModelStore.ready(this)) return
        val epoch=neuralEpoch
        val now=SystemClock.elapsedRealtime()
        if(epoch==neuralScheduleEpoch && now-neuralLastScheduled<2200L) return
        if(!neuralBusy.compareAndSet(false,true)) return
        neuralLastScheduled=now
        neuralScheduleEpoch=epoch
        try {
            val bounds=panelBounds?.let { android.graphics.Rect(it) }
            val frame=NeuralFrame.capture(bitmap,bounds,now)
            // One full view and one zoomed view of the same instant. Alternate coverage.
            neuralZoom=if(neuralZoom==1) 2 else 1
            val focus=NeuralFrame.capture(bitmap,bounds,now,neuralZoom)
            val ownSnapshot=ownDeck
            val rivalSnapshot=rivalDeck
            neuralExecutor.execute {
                try {
                    if(!neuralActive || epoch!=neuralEpoch) return@execute
                    val detector=neuralDetector ?: NeuralArenaDetector(this).also { neuralDetector=it }
                    if(neuralSeenEpoch!=epoch) { neuralTracks.reset(); neuralSeenEpoch=epoch }
                    fun arenaHits(input: NeuralFrame)=detector.infer(input).filter {
                        val type=detector.labels[it.label].kind
                        type=="unit" || type=="building"
                    }
                    val first=arenaHits(frame)
                    if(!neuralActive || epoch!=neuralEpoch) return@execute
                    val second=arenaHits(focus)
                    val candidates=NeuralEvidence.combine(first,second)
                    val permitted=ReplayDeckContext.allowed(replayCards,ownSnapshot+rivalSnapshot)
                    fun allowed(hit: NeuralBoxes.Hit)=ReplayDeckContext.base(detector.labels[hit.label].original) in permitted
                    // Track only permitted, non-conflicting predictions. A discarded class
                    // never becomes a different class merely because that card is in a deck.
                    val usable=candidates.filter { !it.ambiguous && allowed(it.hit) && it.hit.score>=.40f }
                    val tracks=neuralTracks.update(usable.map { it.hit },frame.capturedAt)
                    val named=usable.mapNotNull { candidate ->
                        val track=tracks.firstOrNull { it.hit===candidate.hit } ?: return@mapNotNull null
                        if(candidate.named(true,track.sightings)) track else null
                    }
                    val duration=SystemClock.elapsedRealtime()-now
                    val contextLine="Decks: seu ${ownSnapshot.size}/8 · rival ${rivalSnapshot.size}/8"
                    val remaining=(candidates.size-named.size).coerceAtLeast(0)
                    val text=if(named.isEmpty()) "Nenhum nome provável neste quadro."
                    else named.take(5).joinToString("\n") { track ->
                        val hit=track.hit
                        val region=(if(hit.y()<.5f) "Sup" else "Inf")+(if(hit.x()<.5f) " E" else " D")
                        // Score is an uncalibrated model signal, not a real-world probability.
                        "${detector.labels[hit.label].name.removeSuffix(" Evo")} · $region"
                    }
                    val report="$contextLine\n${named.size} provável(is) · $remaining incerto(s) · ${duration}ms\n$text" +
                        if(rivalSnapshot.isEmpty()) "\nRival sem lista: use Opções." else ""
                    mainHandler.post {
                        if(neuralActive && epoch==neuralEpoch) {
                            neuralText=report;neuralResultAt=SystemClock.elapsedRealtime()
                            refreshPanel?.invoke()
                        }
                    }
                } catch(e: Exception) {
                    mainHandler.post {
                        if(neuralActive && epoch==neuralEpoch) {
                            neuralText="Falha do modelo: "+(e.message?.take(85) ?: e.javaClass.simpleName)
                            neuralResultAt=SystemClock.elapsedRealtime()
                            refreshPanel?.invoke()
                        }
                    }
                } catch(e: LinkageError) {
                    mainHandler.post {
                        if(neuralActive && epoch==neuralEpoch) {
                            neuralText="Runtime neural indisponível neste aparelho."
                            neuralResultAt=SystemClock.elapsedRealtime()
                            refreshPanel?.invoke()
                        }
                    }
                } finally { neuralBusy.set(false) }
            }
        } catch(e: Exception) { neuralBusy.set(false) }
    }

    private fun startCapture() {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            val frameNow = System.currentTimeMillis()
            if (frameNow - lastFrameProcessTime < 700L) {
                image.close()
                return@setOnImageAvailableListener
            }
            if (!processing.compareAndSet(false, true)) {
                image.close()
                return@setOnImageAvailableListener
            }
            lastFrameProcessTime = frameNow
            try {
                val bitmap = imageToBitmap(image)
                if (bitmap != null) {
                    val samples: List<IntArray>
                    val labels: List<String>
                    val images: List<Bitmap>
                    val elixir: Int?
                    val arenaText: String
                    val opponentText: String
                    val mapCells: IntArray
                    val epoch = troopEpoch
                    var troopScene: TroopRecognition.Scene? = null
                    var troopResult: String? = null
                    try {
                        elixir = opponent.own(bitmap, panelBounds) ?: if (panelBounds?.let { it.bottom > bitmap.height * .935 && it.right > bitmap.width * .09 && it.left < bitmap.width * .97 } == true) null else readElixir(bitmap)
                        if (seenReplayGeneration != replayGeneration) { opponent.reset(); spendTracker.reset(); seenReplayGeneration = replayGeneration }
                        opponentText = if (replayMode) { val v = opponent.read(bitmap, panelBounds); "Rival (replay): " + (v?.let { String.format(java.util.Locale.US,"%.1f/10",it) } ?: "sem leitura") + "\n" + spendTracker.update(v, SystemClock.elapsedRealtime()) } else "Rival: ative replay"
                        arenaText = if (learning) { arena.reset(); "Arena: calibração" } else arena.analyze(bitmap, panelBounds)
                        mapCells = arena.mapCells.copyOf()
                        samples = (0..3).map { matcher.sample(bitmap, it) }
                        labels = if (learning) emptyList() else samples.mapIndexed { i, sample -> matcher.identify(bitmap,i,sample) }
                        images = if (learning) (0..3).map { matcher.preview(bitmap,it) } else emptyList()
                        scheduleNeural(bitmap)
                        if (troopActive && replayMode && !learning) {
                            // Separate optional pass: failures must not interrupt the established analyses.
                            runCatching {
                                val scene = TroopSceneCapture.capture(bitmap, panelBounds)
                                troopScene = scene
                                val now = SystemClock.elapsedRealtime()
                                if (lastTroopEpoch != epoch || now-lastTroopScan >= 1400L) {
                                    val refs = troopRefs
                                    if(lastTroopEpoch != epoch) troopBatchIndex=0
                                    troopResult = troopReport(scene, refs)
                                    lastTroopEpoch = epoch
                                    lastTroopScan = now
                                }
                            }.onFailure { troopResult = "Sem análise de tropas neste quadro." }
                        }
                    } finally { bitmap.recycle() }
                    analyzedFrames++
                    val frameNumber = analyzedFrames
                    mainHandler.post {
                        if (troopActive && epoch == troopEpoch) {
                            troopScene?.let { troopLatest = it; troopLatestAt = SystemClock.elapsedRealtime() }
                            troopResult?.let { troopText = it }
                        }
                        latest = samples
                        latestAt = SystemClock.elapsedRealtime()
                        if (learning && images.size == 4) {
                            latestImages = images
                            images.forEachIndexed { i, image -> previews.getOrNull(i)?.setImageBitmap(image) }
                        }
                        if (!learning && replayMode) arenaMap?.update(mapCells)
                        if (!learning) {
                            val cards = labels.mapIndexed { i, label -> "${i+1}: ${stableLabel(i,label)}" }.joinToString("\n")
                            tabText = arrayOf(arenaText, opponentText + "\nSeu elixir: ${elixir ?: "?"}/10", "Refs: ${matcher.count()}/8\n" + cards)
                            summary?.text = "Você: ${elixir ?: "?"}/10 | " + opponentText.substringBefore("\n").replace("Rival (replay):", "Rival:")
                            refreshPanel?.invoke()
                        }
                    }
                }
            } catch (_: Exception) {
                // Falha de um quadro não encerra a captura.
            } finally {
                image.close()
                processing.set(false)
            }
        }, Handler(worker.looper))

        virtualDisplay = projection?.createVirtualDisplay(
            "ClashCoachAI",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            null
        )
    }

    // Barra inferior: estimativa por preenchimento magenta, baseada no layout de replay.
    private fun readElixir(frame: Bitmap): Int? {
        val w = frame.width; val h = frame.height
        var best = -1
        for (yf in listOf(.975f,.979f,.983f,.987f)) {
            val y = (h*yf).toInt().coerceIn(0,h-1)
            var filled = 0; var empty = 0; var gap = 0
            for (i in 0 until 100) {
                val x = (w*(.09f + .87f*(i+.5f)/100)).toInt().coerceIn(0,w-1)
                val c = frame.getPixel(x,y)
                val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                val pink = r > 105 && b > 100 && r-g > 35 && b-g > 30
                if (pink && gap < 4) { filled = i+1; gap = 0 }
                else { gap++; if (r < 100 && g < 125 && b < 150) empty++ }
            }
            if (filled >= 4 && filled + empty >= 65) best = maxOf(best,filled)
        }
        return if (best < 0) null else (best/10).coerceIn(0,10)
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0) return null
        val paddedWidth = rowStride / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        if (cropped !== padded) padded.recycle()
        return cropped
    }

    private fun stableLabel(slot: Int, label: String): String {
        val now = SystemClock.elapsedRealtime()
        if (!label.startsWith("Desconhecida") && !label.startsWith("Sem referência")) {
            lastKnown[slot] = label.substringBefore(" (")
            lastKnownAt[slot] = now
            return label
        }
        val previous = lastKnown[slot]
        if (previous != null && now-lastKnownAt[slot] <= 1400L) return "$previous (transição incerta)"
        lastKnown[slot] = null
        return label
    }
    private fun showSample(view: ImageView, sample: IntArray) {
        val pixels = IntArray(144) { i -> android.graphics.Color.rgb(sample[i*3], sample[i*3+1], sample[i*3+2]) }
        val small = Bitmap.createBitmap(pixels, 12, 12, Bitmap.Config.ARGB_8888)
        view.setImageBitmap(small)
    }
    private fun showOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        loadTroopCatalog()
        val panel = TextView(this).apply {
            text = "CLASH COACH AI\nCaptura ativa\nPreparando análise visual..."
            textSize = 11f
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xDD17251F.toInt())
            setPadding(6, 4, 6, 4)
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val density = resources.displayMetrics.density
        val uiPrefs = getSharedPreferences("overlay_ui", MODE_PRIVATE)
        var normalOpacity=(30+uiPrefs.getInt("opacity",70).coerceIn(0,70))/100f
        var normalWidth = (resources.displayMetrics.widthPixels * uiPrefs.getInt("widthPercent", 48).coerceIn(42, 60) / 100f).toInt()
        val params = WindowManager.LayoutParams(
            normalWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = getSharedPreferences("overlay_ui", MODE_PRIVATE).getInt("x", 18)
            y = getSharedPreferences("overlay_ui", MODE_PRIVATE).getInt("y", 180)
        }
        overlay = panel
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xEE17251F.toInt()) }
        panelRoot = root
        fun button(parent: LinearLayout, label: String, action: (Button) -> Unit): Button {
            val b = Button(this).apply { text = label; textSize = 10f; minHeight = (44*density).toInt(); minimumHeight = (44*density).toInt(); minWidth = 0; minimumWidth = 0; isAllCaps = false; setPadding(4, 0, 4, 0); setOnClickListener { action(this) } }
            parent.addView(b, LinearLayout.LayoutParams(if (parent.orientation == LinearLayout.HORIZONTAL) -2 else -1, (44*density).toInt()))
            return b
        }
        val prefs = getSharedPreferences("overlay_ui", MODE_PRIVATE)
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(header)
        val handle = TextView(this).apply {
            text = "↔ CC AI 0.7.1"; textSize = 11f; setTextColor(-1); setPadding(6,6,6,6)
            contentDescription = "Segure e arraste para mover o painel"
        }
        header.addView(handle, LinearLayout.LayoutParams(0, -2, 1f))
        fun clampPosition() {
            val bounds = android.graphics.Point()
            @Suppress("DEPRECATION")
            windowManager?.defaultDisplay?.getSize(bounds)
            params.x = params.x.coerceIn(0, (bounds.x-root.width).coerceAtLeast(0))
            params.y = params.y.coerceIn(0, (bounds.y-root.height).coerceAtLeast(0))
            if (root.isAttachedToWindow) windowManager?.updateViewLayout(root,params)
        }
        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
        handle.setOnTouchListener { _, event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX=params.x; startY=params.y; touchX=event.rawX; touchY=event.rawY; true }
                MotionEvent.ACTION_MOVE -> { params.x=startX+(event.rawX-touchX).toInt(); params.y=startY+(event.rawY-touchY).toInt(); clampPosition(); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { prefs.edit().putInt("x",params.x).putInt("y",params.y).apply(); true }
                else -> false
            }
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var closeTroopTraining: (() -> Unit)? = null
        val minimizeButton = button(header, "−") { b ->
            val hide = body.visibility == View.VISIBLE
            if (hide) {
                learning=false; frozen=null; controls?.visibility=View.GONE
                closeTroopTraining?.invoke()
            }
            body.visibility = if (hide) View.GONE else View.VISIBLE
            params.width = normalWidth
            refreshPanel?.invoke()
            b.text = if (hide) "+" else "−"
            root.post { clampPosition() }
        }
        minimizeButton.layoutParams = LinearLayout.LayoutParams((48*density).toInt(), (44*density).toInt())
        root.addView(body)
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        body.addView(tabs)
        val tabButtons = mutableListOf<Button>()
        val map = ArenaMapView(this).apply { visibility = View.GONE }
        arenaMap = map
        listOf("Arena", "Elixir", "Cartas").forEachIndexed { i, name ->
            val b = button(tabs, name) {
                closeTroopTraining?.invoke()
                selectedTab = i
                refreshPanel?.invoke(); root.post { clampPosition() }
            }
            b.layoutParams = LinearLayout.LayoutParams(0, (44*density).toInt(), 1f)
            tabButtons.add(b)
        }
        body.addView(panel)
        body.addView(map, LinearLayout.LayoutParams(-1, (90*density).toInt()))
        summary = TextView(this).apply { textSize = 10f; setTextColor(-1); setPadding(8,4,8,4) }
        root.addView(summary)
        val settings = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val troopActions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        body.addView(troopActions)
        val troopGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val troopScroll = android.widget.ScrollView(this).apply {
            addView(troopGroup)
            visibility = View.GONE
        }
        body.addView(troopScroll, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels*.66f).toInt()))
        val preview = TroopCalibrationView(this)
        troopView = preview
        val troopStatus = TextView(this).apply { textSize = 12f; setTextColor(-1); setPadding(8,4,8,4) }
        var chosenTroop = 0
        closeTroopTraining = {
            if (troopTraining) {
                troopTraining = false
                activeTroopDialog?.dismiss()
                preview.showScene(null)
                params.width = normalWidth
                troopText = "Aguardando novo quadro"
                refreshPanel?.invoke()
                root.post { clampPosition() }
            }
        }
        button(troopGroup, "Fechar calibração") { closeTroopTraining?.invoke() }
        troopGroup.addView(TextView(this).apply {
            text = "Toque sobre uma única tropa visível. Ajuste o quadrado para contornar o corpo. A parte cinza está oculta pelo painel."
            textSize=12f; setTextColor(-1); setPadding(8,4,8,4)
        })
        troopGroup.addView(preview, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels*.36f).toInt()))
        val troopSize = SeekBar(this).apply {
            max=TroopRecognition.MAX_SIZE-TroopRecognition.MIN_SIZE
            progress=24-TroopRecognition.MIN_SIZE
            contentDescription="Tamanho da região da tropa"
        }
        troopGroup.addView(TextView(this).apply { text="Tamanho do quadrado"; textSize=11f; setTextColor(-1) })
        troopGroup.addView(troopSize)
        troopSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                preview.selectionSize=TroopRecognition.MIN_SIZE+value
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        var chooser: Button? = null
        fun selectTroop(index: Int) {
            chosenTroop=index
            chooser?.text="Tropa: "+troopNames[chosenTroop]
            troopStatus.text="Referências para esta tropa: ${troopRefs.count { it.label==chosenTroop }}/2"
        }
        fun addTroop() {
            val input=EditText(this).apply {
                hint="Ex.: Valquíria Heroína"
                setSingleLine(true)
                inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                filters=arrayOf(android.text.InputFilter.LengthFilter(60))
            }
            val dialog=AlertDialog.Builder(this)
                .setTitle("Cadastrar nova tropa")
                .setMessage("Digite o nome da tropa, construção ou variante que você deseja reconhecer.")
                .setView(input)
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Cadastrar",null)
                .create()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if(showTroopDialog(dialog)) {
                dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                input.requestFocus()
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val name=input.text.toString()
                    val index=registerTroop(name)
                    if(index==null) input.error="Informe um nome válido (até 60 caracteres) ou verifique o limite de 256 tipos."
                    else { selectTroop(index); dialog.dismiss() }
                }
                input.postDelayed({
                    if(dialog.isShowing && input.hasFocus())
                        (getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                            ?.showSoftInput(input,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                },180L)
            } else troopStatus.text="Não foi possível abrir o teclado. Verifique a permissão de janela flutuante."
        }
        chooser=button(troopGroup, "Tropa: "+troopNames[chosenTroop]) {
            val ids=troopNames.indices.sortedBy { normalizedTroopName(troopNames[it]) }
            val options=(listOf("+ Cadastrar nova tropa") + ids.map { troopNames[it] }).toTypedArray()
            val dialog=AlertDialog.Builder(this)
                .setTitle("Escolher tropa")
                .setItems(options) { _, which ->
                    if(which==0) addTroop() else selectTroop(ids[which-1])
                }
                .setNegativeButton("Fechar",null)
                .create()
            if(!showTroopDialog(dialog)) troopStatus.text="Não foi possível abrir a lista."
        }
        button(troopGroup, "+ Cadastrar nova tropa") { addTroop() }
        button(troopGroup, "Salvar referência de tropa") {
            val sample=preview.learn(chosenTroop)
            if(sample==null) {
                troopStatus.text=if(!preview.selectionValid) "Escolha uma área visível dentro da arena." else "Poucos detalhes. Ajuste a seleção e tente de novo."
            } else {
                val others=troopRefs.filter { it.label!=chosenTroop }
                val same=(troopRefs.filter { it.label==chosenTroop }+sample).takeLast(2)
                saveTroopRefs(others+same)
                troopStatus.text="Salvo: ${troopNames[chosenTroop]} (${same.size}/2). Feche a calibração para testar."
            }
        }
        troopGroup.addView(troopStatus)
        button(troopGroup, "Limpar referências desta tropa") {
            saveTroopRefs(troopRefs.filter { it.label!=chosenTroop })
            troopStatus.text="Referências de ${troopNames[chosenTroop]} apagadas."
        }
        button(troopActions, "Congelar arena / aprender") {
            val scene=troopLatest
            if(!replayMode || scene==null || SystemClock.elapsedRealtime()-troopLatestAt>2500L) {
                troopText="Ative o replay e aguarde um quadro recente."
                refreshPanel?.invoke()
            } else {
                troopTraining=true
                preview.showScene(scene)
                troopStatus.text="Escolha uma tropa da lista ou cadastre um nome novo. Selecione a região e salve."
                params.width=minOf((350*density).toInt(),resources.displayMetrics.widthPixels)
                refreshPanel?.invoke()
                root.post { clampPosition() }
            }
        }
        var optionsButton: Button? = null
        refreshPanel = {
            val troopPage = selectedTab == 3 && !learning && settings.visibility != View.VISIBLE
            val active = troopPage && replayMode && !troopTraining && body.visibility == View.VISIBLE
            if (active != troopActive) {
                troopEpoch++
                troopActive=active
                troopLatest=null
                troopLatestAt=0L
                if (active) troopText="Aguardando novo quadro"
            }
            val newNeuralActive=selectedTab==4 && !learning && !troopTraining && replayMode &&
                settings.visibility!=View.VISIBLE && body.visibility==View.VISIBLE
            if(newNeuralActive!=neuralActive) {
                neuralEpoch++
                neuralActive=newNeuralActive
                neuralResultAt=0L
                neuralText="Aguardando análise..."
            }
            root.alpha=if(troopTraining) 1f else normalOpacity
            root.setBackgroundColor(if(troopTraining) 0xFF17251F.toInt() else 0xEE17251F.toInt())
            if (!learning) panel.text = when(selectedTab) {
                0 -> "Movimento na arena"
                3 -> "Tropas · ${troopRefs.map { it.label }.distinct().size} tipos · ${troopRefs.size} refs.\n" +
                    if (!replayMode) "Ative o replay nas opções." else "Semelhanças (experimental):\n$troopText"
                4 -> when {
                    !replayMode -> "IA neural · ative Replay nas opções."
                    !NeuralModelStore.ready(this) -> "IA neural · importe o modelo na tela inicial."
                    neuralResultAt>0L && SystemClock.elapsedRealtime()-neuralResultAt>7000L -> "IA neural · aguardando nova leitura."
                    else -> "IA neural · replay\n$neuralText"
                }
                else -> tabText[selectedTab]
            }
            panel.visibility = if (!troopTraining && (learning || (settings.visibility != View.VISIBLE && selectedTab != 0))) View.VISIBLE else View.GONE
            map.visibility = if (!learning && selectedTab == 0 && replayMode && settings.visibility != View.VISIBLE) View.VISIBLE else View.GONE
            troopActions.visibility=if(troopPage && !troopTraining && replayMode) View.VISIBLE else View.GONE
            troopScroll.visibility=if(troopTraining) View.VISIBLE else View.GONE
            tabs.visibility=if(troopTraining) View.GONE else View.VISIBLE
            optionsButton?.visibility=if(troopTraining) View.GONE else View.VISIBLE
            tabButtons.forEachIndexed { i, b -> b.isSelected = i == selectedTab; b.alpha = if (i == selectedTab) 1f else .65f }
        }
        optionsButton = button(body, "Opções") { settings.visibility = if (settings.visibility == View.VISIBLE) View.GONE else View.VISIBLE; refreshPanel?.invoke(); root.post { clampPosition() } }
        body.addView(settings)
        val opacity = SeekBar(this).apply {
            max=70; progress=prefs.getInt("opacity",70).coerceIn(0,70)
            contentDescription="Opacidade do painel"
        }
        settings.addView(opacity)
        settings.addView(TextView(this).apply { text = "Largura do painel"; textSize = 10f; setTextColor(-1) })
        val widthSlider = SeekBar(this).apply { max = 18; progress = uiPrefs.getInt("widthPercent", 48).coerceIn(42,60)-42 }
        settings.addView(widthSlider)
        widthSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                normalWidth = (resources.displayMetrics.widthPixels * (42+value)/100f).toInt()
                if (!learning) { params.width = normalWidth; root.post { clampPosition() } }
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) { uiPrefs.edit().putInt("widthPercent",42+widthSlider.progress).apply() }
        })
        button(settings, "Replay: desligado") { b -> replayMode = !replayMode; replayGeneration++; rivalDeck=emptySet(); updateDeckContext(); arenaMap?.update(IntArray(48) { -1 }); b.text = if (replayMode) "Replay: ligado" else "Replay: desligado"; refreshPanel?.invoke(); root.post { clampPosition() } }
        button(settings, "Contexto dos decks") {
            val dialog=AlertDialog.Builder(this).setTitle("Contexto do replay")
                .setItems(arrayOf("Seu deck (${ownDeck.size}/8)", "Deck rival (${rivalDeck.size}/8)", "Novo replay / limpar rival")) { _,which ->
                    when(which) {
                        0 -> selectReplayDeck(true)
                        1 -> selectReplayDeck(false)
                        2 -> { rivalDeck=emptySet(); replayGeneration++; updateDeckContext() }
                    }
                }.setNegativeButton("Fechar",null).create()
            showTroopDialog(dialog)
        }
        button(settings, "IA neural (replay)") {
            learning=false;frozen=null;controls?.visibility=View.GONE
            params.width=normalWidth
            selectedTab=4
            settings.visibility=View.GONE
            refreshPanel?.invoke();root.post { clampPosition() }
        }
        button(settings, "Tropas (manual)") {
            learning=false; frozen=null; controls?.visibility=View.GONE
            params.width=normalWidth
            selectedTab=3
            troopText="Aguardando novo quadro"
            settings.visibility=View.GONE
            refreshPanel?.invoke()
            root.post { clampPosition() }
        }
        root.alpha=normalOpacity
        opacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) { normalOpacity=(30+value)/100f; if(!troopTraining) root.alpha=normalOpacity }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) { prefs.edit().putInt("opacity",opacity.progress).apply() }
        })
        button(settings, "Calibrar / fechar") {
            learning = !learning
            if (learning && selectedTab >= 3) selectedTab=2
            frozen = null
            controls?.visibility = if (learning) android.view.View.VISIBLE else android.view.View.GONE
            if (learning) overlay?.text = "Pause o replay. Escolha a posição e congele."
            params.width = if (learning) minOf((300*density).toInt(), resources.displayMetrics.widthPixels) else normalWidth
            refreshPanel?.invoke(); root.post { clampPosition() }
        }
        val group = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = android.view.View.VISIBLE }

        val calibrationScroll = android.widget.ScrollView(this).apply { addView(group); layoutParams = LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels*.35f).toInt()); visibility = View.GONE }
        body.addView(calibrationScroll)
        controls = calibrationScroll
        val previewRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        group.addView(previewRow)
        val dp = resources.displayMetrics.density
        repeat(4) { i ->
            val image = ImageView(this).apply { layoutParams = LinearLayout.LayoutParams((48*dp).toInt(), (58*dp).toInt()); contentDescription = "Posição ${i+1}" }
            previews.add(image); previewRow.addView(image)
        }
        fun adjust(label: String, minus: () -> Unit, plus: () -> Unit) {
            val row = LinearLayout(this); group.addView(row)
            fun changed() { frozen = null; geometryChangedAt = SystemClock.elapsedRealtime(); status?.text = "Aguarde a nova prévia" }
            button(row, "$label -") { minus(); changed() }
            button(row, "$label +") { plus(); changed() }
        }
        adjust("X", { matcher.offsetX = (matcher.offsetX - .01f).coerceAtLeast(-.14f) }, { matcher.offsetX = (matcher.offsetX + .01f).coerceAtMost(.30f) })
        adjust("Y", { matcher.offsetY = (matcher.offsetY - .01f).coerceAtLeast(-.25f) }, { matcher.offsetY = (matcher.offsetY + .01f).coerceAtMost(.035f) })
        adjust("Espaço", { matcher.spacing = (matcher.spacing - .01f).coerceAtLeast(.08f) }, { matcher.spacing = (matcher.spacing + .01f).coerceAtMost(.22f) })
        button(group, "Posição 1") { b -> slot = (slot + 1) % 4; b.text = "Posição ${slot+1}"; frozen = null }
        button(group, "Congelar referência") {
            frozen = if (SystemClock.elapsedRealtime() - latestAt < 2500 && latestAt > geometryChangedAt + 800) latest.getOrNull(slot)?.copyOf() else null
            frozen?.let { sample -> frozenPreview?.let { view -> latestImages.getOrNull(slot)?.let { view.setImageBitmap(it) } ?: showSample(view, sample) } }
            status?.text = if (frozen != null) "Posição ${slot+1} congelada" else "Sem quadro recente"
        }
        frozenPreview = ImageView(this).apply { layoutParams = LinearLayout.LayoutParams((64*dp).toInt(), (64*dp).toInt()) }
        group.addView(frozenPreview)
        button(group, matcher.names[0]) { b -> card = (card + 1) % matcher.names.size; b.text = matcher.names[card] }
        button(group, "Salvar referência") {
            val sample = frozen
            if (sample != null) { matcher.save(card, sample); frozen = null; status?.text = "Salvo: ${matcher.names[card]} (${matcher.count()}/8)" }
            else status?.text = "Congele a posição primeiro"
        }
        button(group, "Limpar carta selecionada") { matcher.clear(card); frozen = null; status?.text = "Referências apagadas: ${matcher.names[card]}" }
        status = TextView(this).apply { setTextColor(0xFFFFFFFF.toInt()); textSize = 11f }
        group.addView(status)
        fun updateBounds() {
            val location = IntArray(2)
            root.getLocationOnScreen(location)
            panelBounds = android.graphics.Rect(location[0], location[1], location[0]+root.width, location[1]+root.height)
        }
        root.viewTreeObserver.addOnGlobalLayoutListener { updateBounds() }
        root.viewTreeObserver.addOnPreDrawListener { updateBounds(); true }
        windowManager?.addView(root, params)
        refreshPanel?.invoke()
        root.post { clampPosition() }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Clash Coach AI ativo")
            .setContentText("Análise visual experimental em execução.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Clash Coach AI",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        activeTroopDialog?.dismiss()
        activeTroopDialog=null
        neuralActive=false
        neuralEpoch++
        runCatching { neuralExecutor.execute { runCatching { neuralDetector?.close() };neuralDetector=null } }
        neuralExecutor.shutdown()
        troopActive=false
        troopEpoch++
        troopView?.showScene(null)
        troopLatest=null
        panelRoot?.let { view -> runCatching { windowManager?.removeView(view) } }
        virtualDisplay?.release()
        imageReader?.close()
        worker.quitSafely()
        projection?.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
