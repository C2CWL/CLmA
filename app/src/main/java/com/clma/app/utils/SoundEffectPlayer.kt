package com.clma.app.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.annotation.RawRes

class SoundEffectPlayer(private val context: Context) {
    private val samples = mutableMapOf<Int, Int>()
    private val ready = mutableSetOf<Int>()
    private val queuedVolumes = mutableMapOf<Int, Float>()
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0) {
                ready.add(id)
                queuedVolumes.remove(id)?.let { playSample(id, it) }
            }
        }
    }

    private fun sampleFor(@RawRes resId: Int): Int =
        samples.getOrPut(resId) { pool.load(context, resId, 1) }

    private fun playSample(id: Int, volume: Float) {
        pool.play(id, volume, volume, 0, 0, 1f)
    }

    fun preload(@RawRes vararg resIds: Int) {
        for (resId in resIds) sampleFor(resId)
    }

    fun play(@RawRes resId: Int, volume: Float = 1f) {
        val id = sampleFor(resId)
        if (id in ready) playSample(id, volume) else queuedVolumes[id] = volume
    }

    fun release() {
        pool.release()
        samples.clear()
        ready.clear()
        queuedVolumes.clear()
    }
}
