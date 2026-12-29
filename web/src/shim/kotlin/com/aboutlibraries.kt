package com.mikepenz.aboutlibraries.ui.compose.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.mikepenz.aboutlibraries.Libs

@Composable fun produceLibraries(id: Int): State<Libs?> = produceState<Libs?>(null) { value = Libs.Builder().withJson(web.AndroidRes.fetch("res/raw/aboutlibraries.json").decodeToString()).build() }
