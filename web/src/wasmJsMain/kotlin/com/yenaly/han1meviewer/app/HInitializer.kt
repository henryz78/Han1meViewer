package com.yenaly.han1meviewer.app

import android.content.Context
import com.yenaly.han1meviewer.base.BaseInitializer
import com.yenaly.han1meviewer.logic.prefs.AppDataStore

class HInitializer : BaseInitializer() {
    override fun create(context: Context) { super.create(context); AppDataStore.init(context) }
}
