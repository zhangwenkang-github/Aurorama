package dev.jdtech.mpv

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.binding.MpvPlaybackEvent
import dev.jdtech.mpv.binding.MpvSourceCommandResult
import dev.jdtech.mpv.binding.MpvSourceEventGate
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

internal data class MpvSourceCommandNativeResult(
    val playlistEntryId: Long,
    val nativeGenerationAfterCommand: Long,
)

internal interface MpvSourceCommandBackend {
    fun nativeGeneration(instance: Long): Long

    fun beginSourceEventBarrier(instance: Long) = Unit

    fun endSourceEventBarrier(instance: Long) = Unit

    fun commandForSource(instance: Long, command: Array<String>): MpvSourceCommandNativeResult
}

@Suppress("unused")
class MPVLib private constructor(nativePtr: Long) {
    private var nativeInstance: Long = 0
    private val observers = mutableListOf<EventObserver>()
    private val logObservers = mutableListOf<LogObserver>()
    private val sourceEvents = MpvSourceEventGate()
    private val sourceEventLock = Any()
    private val sourceEventIngressLock = Any()
    private val sourceCommandLock = Any()
    private val sourceEventIngressGeneration = AtomicLong()
    private val sourceEventCommandOpen = AtomicBoolean(false)
    private var sourceCommandBackend: MpvSourceCommandBackend =
        object : MpvSourceCommandBackend {
            override fun nativeGeneration(instance: Long) = nativeGetNativeGeneration(instance)

            override fun beginSourceEventBarrier(instance: Long) = nativeBeginSourceEventBarrier(instance)

            override fun endSourceEventBarrier(instance: Long) = nativeEndSourceEventBarrier(instance)

            override fun commandForSource(instance: Long, command: Array<String>) = nativeCommandForSource(instance, command)
                ?.takeIf { it.size >= 2 }
                ?.let { MpvSourceCommandNativeResult(it[0], it[1]) }
                ?: MpvSourceCommandNativeResult(-1L, nativeGetNativeGeneration(instance))
        }

    internal constructor(
        nativePtr: Long,
        sourceCommandBackend: MpvSourceCommandBackend,
    ) : this(nativePtr) {
        nativeInstance = nativePtr
        this.sourceCommandBackend = sourceCommandBackend
    }

    companion object {
        private fun loadNativeLibraries() {
            val libs = arrayOf("mpv", "player")
            for (lib in libs) {
                System.loadLibrary(lib)
            }
        }

        @JvmStatic
        fun create(context: Context): MPVLib? {
            loadNativeLibraries()
            val appCtx = context.applicationContext

            val instance = MPVLib(0L)

            val ptr = instance.nativeCreate(instance, appCtx)
            if (ptr == 0L) {
                return null
            }

            instance.nativeInstance = ptr
            return instance
        }
    }

    private fun checkCreated() {
        if (nativeInstance == 0L) {
            throw IllegalStateException("MPVLib is not initialized")
        }
    }

    private external fun nativeCreate(thiz: MPVLib, appctx: Context): Long

    fun init() {
        checkCreated()
        nativeInit(nativeInstance)
    }
    private external fun nativeInit(instance: Long)

    fun destroy() {
        checkCreated()
        nativeDestroy(nativeInstance)
        nativeInstance = 0
    }
    private external fun nativeDestroy(instance: Long)

    fun attachSurface(surface: Surface) {
        checkCreated()
        nativeAttachSurface(nativeInstance, surface)
    }
    private external fun nativeAttachSurface(instance: Long, surface: Surface)

    fun detachSurface() {
        checkCreated()
        nativeDetachSurface(nativeInstance)
    }
    private external fun nativeDetachSurface(instance: Long)

    fun command(cmd: Array<String>): Boolean {
        checkCreated()
        return nativeCommand(nativeInstance, cmd)
    }
    private external fun nativeCommand(instance: Long, cmd: Array<String>): Boolean

    fun commandForSource(cmd: Array<String>, actionGeneration: Long): MpvSourceCommandResult =
        synchronized(sourceCommandLock) {
            checkCreated()
            sourceEventCommandOpen.set(false)
            sourceCommandBackend.beginSourceEventBarrier(nativeInstance)
            try {
                synchronized(sourceEventIngressLock) {
                    val nativeResult = sourceCommandBackend.commandForSource(nativeInstance, cmd)
                    val playlistEntryId = nativeResult.playlistEntryId
                    synchronized(sourceEventLock) {
                        if (playlistEntryId <= 0L) {
                            sourceEvents.disarm()
                            sourceEventCommandOpen.set(false)
                            MpvSourceCommandResult(accepted = false)
                        } else {
                            sourceEvents.arm(
                                playlistEntryId,
                                actionGeneration,
                                nativeResult.nativeGenerationAfterCommand,
                                sourceEventIngressGeneration.get(),
                            )
                            sourceEventCommandOpen.set(true)
                            MpvSourceCommandResult(
                                accepted = true,
                                playlistEntryId = playlistEntryId,
                            )
                        }
                    }
                }
            } finally {
                sourceCommandBackend.endSourceEventBarrier(nativeInstance)
            }
        }
    private external fun nativeCommandForSource(instance: Long, cmd: Array<String>): LongArray?
    private external fun nativeBeginSourceEventBarrier(instance: Long)
    private external fun nativeEndSourceEventBarrier(instance: Long)
    private external fun nativeGetNativeGeneration(instance: Long): Long

    fun setOptionString(name: String, value: String): Int {
        checkCreated()
        return nativeSetOptionString(nativeInstance, name, value)
    }
    private external fun nativeSetOptionString(instance: Long, name: String, value: String): Int

    fun getPropertyInt(property: String): Int? {
        checkCreated()
        return nativeGetPropertyInt(nativeInstance, property)
    }
    private external fun nativeGetPropertyInt(instance: Long, property: String): Int?

    fun setPropertyInt(property: String, value: Int) {
        checkCreated()
        nativeSetPropertyInt(nativeInstance, property, value)
    }
    private external fun nativeSetPropertyInt(instance: Long, property: String, value: Int)

    fun getPropertyDouble(property: String): Double? {
        checkCreated()
        return nativeGetPropertyDouble(nativeInstance, property)
    }
    private external fun nativeGetPropertyDouble(instance: Long, property: String): Double?

    fun setPropertyDouble(property: String, value: Double) {
        checkCreated()
        nativeSetPropertyDouble(nativeInstance, property, value)
    }
    private external fun nativeSetPropertyDouble(instance: Long, property: String, value: Double)

    fun getPropertyBoolean(property: String): Boolean? {
        checkCreated()
        return nativeGetPropertyBoolean(nativeInstance, property)
    }
    private external fun nativeGetPropertyBoolean(instance: Long, property: String): Boolean?

    fun setPropertyBoolean(property: String, value: Boolean) {
        checkCreated()
        nativeSetPropertyBoolean(nativeInstance, property, value)
    }
    private external fun nativeSetPropertyBoolean(instance: Long, property: String, value: Boolean)

    fun getPropertyString(property: String): String? {
        checkCreated()
        return nativeGetPropertyString(nativeInstance, property)
    }
    private external fun nativeGetPropertyString(instance: Long, property: String): String?

    fun setPropertyString(property: String, value: String) {
        checkCreated()
        nativeSetPropertyString(nativeInstance, property, value)
    }
    private external fun nativeSetPropertyString(instance: Long, property: String, value: String)

    fun observeProperty(property: String, format: Int) {
        checkCreated()
        nativeObserveProperty(nativeInstance, property, format)
    }
    private external fun nativeObserveProperty(instance: Long, property: String, format: Int)

    fun addObserver(o: EventObserver) {
        synchronized(observers) {
            observers.add(o)
        }
    }

    fun removeObserver(o: EventObserver) {
        synchronized(observers) {
            observers.remove(o)
        }
    }

    fun eventProperty(property: String, value: Long) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    fun eventProperty(property: String, value: Double) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    fun eventProperty(property: String, value: Boolean) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    fun eventProperty(property: String, value: String) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    fun eventProperty(property: String) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property)
        }
    }

    fun event(eventId: Int) {
        synchronized(observers) {
            for (o in observers)
                o.event(eventId)
        }
    }

    fun eventWithIdentity(
        eventId: Int,
        playlistEntryId: Long,
        nativeGeneration: Long,
    ) {
        val armGeneration = sourceEvents.currentArmGeneration()
        val ingressGeneration = sourceEventIngressGeneration.incrementAndGet()
        synchronized(sourceEventIngressLock) {
            synchronized(sourceEventLock) {
                if (!sourceEventCommandOpen.get()) return
                val event =
                    sourceEvents.accept(
                        eventId,
                        playlistEntryId,
                        nativeGeneration,
                        ingressGeneration,
                        armGeneration,
                    ) ?: return
                synchronized(observers) {
                    for (observer in observers) observer.playbackEvent(event)
                }
            }
        }
    }

    fun resetSourceEvents() =
        synchronized(sourceEventIngressLock) {
            synchronized(sourceEventLock) {
                sourceEventCommandOpen.set(false)
                sourceEvents.disarm()
            }
        }

    fun addLogObserver(o: LogObserver) {
        synchronized(logObservers) {
            logObservers.add(o)
        }
    }

    fun removeLogObserver(o: LogObserver) {
        synchronized(logObservers) {
            logObservers.remove(o)
        }
    }

    fun logMessage(prefix: String, level: Int, text: String) {
        synchronized(logObservers) {
            for (o in logObservers)
                o.logMessage(prefix, level, text)
        }
    }

    interface EventObserver {
        fun eventProperty(property: String)
        fun eventProperty(property: String, value: Long)
        fun eventProperty(property: String, value: Double)
        fun eventProperty(property: String, value: Boolean)
        fun eventProperty(property: String, value: String)
        fun event(eventId: Int)

        fun playbackEvent(event: MpvPlaybackEvent) = event(event.eventId)
    }

    interface LogObserver {
        fun logMessage(prefix: String, level: Int, text: String)
    }

    object MpvFormat {
        const val MPV_FORMAT_NONE: Int = 0
        const val MPV_FORMAT_STRING: Int = 1
        const val MPV_FORMAT_OSD_STRING: Int = 2
        const val MPV_FORMAT_FLAG: Int = 3
        const val MPV_FORMAT_INT64: Int = 4
        const val MPV_FORMAT_DOUBLE: Int = 5
        const val MPV_FORMAT_NODE: Int = 6
        const val MPV_FORMAT_NODE_ARRAY: Int = 7
        const val MPV_FORMAT_NODE_MAP: Int = 8
        const val MPV_FORMAT_BYTE_ARRAY: Int = 9
    }

    object MpvEvent {
        const val MPV_EVENT_NONE: Int = 0
        const val MPV_EVENT_SHUTDOWN: Int = 1
        const val MPV_EVENT_LOG_MESSAGE: Int = 2
        const val MPV_EVENT_GET_PROPERTY_REPLY: Int = 3
        const val MPV_EVENT_SET_PROPERTY_REPLY: Int = 4
        const val MPV_EVENT_COMMAND_REPLY: Int = 5
        const val MPV_EVENT_START_FILE: Int = 6
        const val MPV_EVENT_END_FILE: Int = 7
        const val MPV_EVENT_FILE_LOADED: Int = 8
        @Deprecated("")
        const val MPV_EVENT_IDLE: Int = 11
        @Deprecated("")
        const val MPV_EVENT_TICK: Int = 14
        const val MPV_EVENT_CLIENT_MESSAGE: Int = 16
        const val MPV_EVENT_VIDEO_RECONFIG: Int = 17
        const val MPV_EVENT_AUDIO_RECONFIG: Int = 18
        const val MPV_EVENT_SEEK: Int = 20
        const val MPV_EVENT_PLAYBACK_RESTART: Int = 21
        const val MPV_EVENT_PROPERTY_CHANGE: Int = 22
        const val MPV_EVENT_QUEUE_OVERFLOW: Int = 24
        const val MPV_EVENT_HOOK: Int = 25
    }

    object MpvLogLevel {
        const val MPV_LOG_LEVEL_NONE: Int = 0
        const val MPV_LOG_LEVEL_FATAL: Int = 10
        const val MPV_LOG_LEVEL_ERROR: Int = 20
        const val MPV_LOG_LEVEL_WARN: Int = 30
        const val MPV_LOG_LEVEL_INFO: Int = 40
        const val MPV_LOG_LEVEL_V: Int = 50
        const val MPV_LOG_LEVEL_DEBUG: Int = 60
        const val MPV_LOG_LEVEL_TRACE: Int = 70
    }
}
