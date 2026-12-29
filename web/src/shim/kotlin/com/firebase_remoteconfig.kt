package com.google.firebase.remoteconfig

import com.google.firebase.Firebase
import com.yenaly.han1meviewer.constant.FirebaseConstants

/** 与应用从未成功拉取远端配置时的行为一致：使用内置默认值。 */
class FirebaseRemoteConfig internal constructor() { fun getBoolean(k: String): Boolean = FirebaseConstants.remoteConfigDefaults[k] as? Boolean ?: false }
private val instance = FirebaseRemoteConfig()
val Firebase.remoteConfig get() = instance
