package com.koy.videodownloader.engine

import com.koy.videodownloader.domain.model.EngineInfo
import com.koy.videodownloader.domain.model.ExtractorUpdateResult

class ExtractorUpdater(private val pythonEngine: PythonEngine) {

    suspend fun getCurrentInfo(): EngineInfo = pythonEngine.getEngineInfo()

    suspend fun updateYtDlp(): ExtractorUpdateResult = pythonEngine.checkAndUpdateExtractor()
}
