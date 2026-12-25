package com.olbyine.music.data

import com.ttmusic.app.YinNativeBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The existing Yin preferences remain the source of truth. Select through
 * original UI's ChoiceRow/SettingSwitch, but never relabel an unsupported
 * upstream option as if the native backend had implemented it. */
internal object YinMediaPreferences {
    private val _motion=MutableStateFlow(com.ttmusic.app.Prefs.get("motion","on")!="off")
    val motion=_motion.asStateFlow()
    fun motion(value:Boolean){
        com.ttmusic.app.Prefs.put("motion",if(value)"on" else "off")
        _motion.value=value
    }
    private val _quality=MutableStateFlow(YinNativeBridge.preferredQuality())
    val quality=_quality.asStateFlow()
    private val _actualQuality=MutableStateFlow<String?>(null)
    val actualQuality=_actualQuality.asStateFlow()
    fun actualQuality(value:String?){_actualQuality.value=value?.takeIf { q->qualityOptions.any { it.first==q } }}
    fun switchCurrent(value:String){
        if(qualityOptions.none { it.first==value })return
        quality(value)
        YinNativeBridge.quality(value)
    }
    val qualityOptions=listOf("128k" to "标准 128K", "320k" to "高品质 320K", "flac" to "无损 FLAC", "flac24bit" to "24-bit FLAC")
    fun quality(value:String){
        if(qualityOptions.none { it.first==value })return
        YinNativeBridge.preferredQuality(value)
        _quality.value=YinNativeBridge.preferredQuality()
    }
    private val _carMode=MutableStateFlow(YinNativeBridge.carMode())
    val carMode=_carMode.asStateFlow()
    val carOptions=listOf("auto" to "自动识别", "on" to "始终开启", "off" to "关闭")
    fun carMode(value:String){
        if(carOptions.none { it.first==value })return
        YinNativeBridge.carMode(value)
        _carMode.value=YinNativeBridge.carMode()
    }
}
