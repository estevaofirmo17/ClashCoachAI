package br.com.clashcoachai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.nio.FloatBuffer

class NeuralArenaDetector(context: Context) : AutoCloseable {
    private val env=OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inputName: String
    val labels: List<Label>
    data class Label(val original: String, val name: String, val kind: String)
    private val plane=NeuralFrame.WIDTH*NeuralFrame.HEIGHT
    private val input=FloatArray(plane*3)
    init {
        labels=context.assets.open("neural_labels.tsv").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() }.map { line ->
                val parts=line.split('\t')
                require(parts.size==3)
                Label(parts[0],parts[1],parts[2])
            }.toList()
        }
        require(labels.size==174)
        val model=NeuralModelStore.file(context)
        require(NeuralModelStore.ready(context)) { "Modelo não instalado" }
        val options=OrtSession.SessionOptions()
        val loaded: OrtSession
        try {
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            loaded=env.createSession(model.absolutePath,options)
        } finally { options.close() }
        try {
            inputName=loaded.inputNames.single()
            val shape=(loaded.inputInfo[inputName]?.info as? TensorInfo)?.shape
            require(shape?.contentEquals(longArrayOf(1,3,960,640))==true) { "Entrada de modelo incompatível" }
            val out=(loaded.outputInfo.values.single().info as? TensorInfo)?.shape
            require(out!=null && out.size==3 && out[0]==1L && out[1]==178L && out[2]>0L) { "Saída de modelo incompatível" }
        } catch(e: Exception) { loaded.close(); throw e }
        session=loaded
    }
    fun infer(frame: NeuralFrame): List<NeuralBoxes.Hit> {
        for(i in 0 until plane) {
            val c=frame.pixels[i]
            input[i]=((c ushr 16) and 255)/255f
            input[i+plane]=((c ushr 8) and 255)/255f
            input[i+2*plane]=(c and 255)/255f
        }
        OnnxTensor.createTensor(env,FloatBuffer.wrap(input),longArrayOf(1,3,960,640)).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val data=result[0].value as? Array<Array<FloatArray>> ?: error("Tensor não suportado")
                require(data.size==1)
                return NeuralBoxes.decode(data[0],frame.geom,labels.size,0.28f).map(frame::toArena)
            }
        }
    }
    override fun close(){session.close()}
}
