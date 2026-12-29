package android.media

class AudioFocusRequest private constructor(val listener: AudioManager.OnAudioFocusChangeListener?) {
    class Builder(gain: Int) {
        private var l: AudioManager.OnAudioFocusChangeListener? = null
        fun setOnAudioFocusChangeListener(x: AudioManager.OnAudioFocusChangeListener) = apply { l = x }
        fun setAudioAttributes(a: Any?) = this
        fun build() = AudioFocusRequest(l)
    }
}
/** 音量：网页改不了系统音量，以 15 级映射到播放器自身音量。 */
class AudioManager internal constructor() {
    fun interface OnAudioFocusChangeListener { fun onAudioFocusChange(change: Int) }
    fun getStreamMaxVolume(s: Int) = MAX
    fun getStreamMinVolume(s: Int) = 0
    fun getStreamVolume(s: Int) = (web.PlayerVolume.value * MAX + 0.5f).toInt()
    fun setStreamVolume(s: Int, v: Int, f: Int) { web.PlayerVolume.value = v.coerceIn(0, MAX) / MAX.toFloat() }
    fun requestAudioFocus(r: AudioFocusRequest) = 1
    fun abandonAudioFocusRequest(r: AudioFocusRequest) = 1
    companion object {
        private const val MAX = 15
        const val STREAM_MUSIC = 3; const val AUDIOFOCUS_GAIN = 1; const val AUDIOFOCUS_GAIN_TRANSIENT = 2
        const val AUDIOFOCUS_LOSS = -1; const val AUDIOFOCUS_LOSS_TRANSIENT = -2; const val AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK = -3
        const val FLAG_SHOW_UI = 1
    }
}
