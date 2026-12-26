package br.com.clashcoachai

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Import only the verified model from the separately distributed release bundle. */
object NeuralModelStore {
    const val MODEL_SIZE=13755498L
    const val SHA256="e2f7f2d7cf28c743aa97875e506372a5dfc3dfddf151ee5acb3244dbfe106691"
    fun file(context: Context)=File(context.filesDir,"cc_arena_v1.onnx")
    fun ready(context: Context)=file(context).let { it.isFile && it.length()==MODEL_SIZE }
    fun importBundle(context: Context, uri: Uri) {
        val target=file(context)
        val temp=File(context.filesDir,"cc_arena_v1.part")
        var found=false
        val digest=MessageDigest.getInstance("SHA-256")
        temp.delete()
        try {
            val input=context.contentResolver.openInputStream(uri) ?: error("Arquivo inacessível")
            ZipInputStream(input.buffered()).use { zip ->
                val buf=ByteArray(64*1024)
                var entries=0
                while(true) {
                    val entry=zip.nextEntry ?: break
                    if(++entries>16) throw IOException("Pacote incompatível")
                    if(entry.name=="arena.onnx" && !entry.isDirectory) {
                        if(found) throw IOException("Modelo duplicado")
                        var total=0L
                        temp.outputStream().buffered().use { out ->
                            while(true) {
                                val n=zip.read(buf)
                                if(n<0) break
                                total+=n
                                if(total>MODEL_SIZE) throw IOException("Tamanho incorreto")
                                out.write(buf,0,n)
                                digest.update(buf,0,n)
                            }
                        }
                        if(total!=MODEL_SIZE) throw IOException("Modelo incompleto")
                        found=true
                    } else {
                        // Limit decompression of ancillary license/documentation entries.
                        var total=0L
                        while(true) {
                            val n=zip.read(buf)
                            if(n<0) break
                            total+=n
                            if(total>512*1024L) throw IOException("Entrada inesperada")
                        }
                    }
                    zip.closeEntry()
                }
            }
            if(!found) throw IOException("arena.onnx não encontrado")
            val hex=digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            if(hex!=SHA256) throw IOException("Modelo diferente da versão verificada")
            Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }
}
