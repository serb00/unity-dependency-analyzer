package com.serb00.dependencyanalyzer.listeners

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileEvent
import com.intellij.openapi.vfs.VirtualFileListener
import com.serb00.dependencyanalyzer.services.AutomatedCheckService
import com.serb00.dependencyanalyzer.settings.DependencyAnalyzerSettings

/**
 * Listens for C# file save events and triggers automated dependency analysis
 */
class FileSaveListener(private val project: Project) : VirtualFileListener {
    
    private val logger = thisLogger()
    
    override fun contentsChanged(event: VirtualFileEvent) {
        val file = event.file
        
        if (!shouldProcessFile(file)) {
            return
        }
        
        val settings = DependencyAnalyzerSettings.getInstance()
        if (!settings.enableAutomatedChecks || !settings.runOnFileSave) {
            logger.debug("File save monitoring disabled or not configured for file saves")
            return
        }
        
        val automatedCheckService = AutomatedCheckService.getInstance(project)
        val relativePath = getRelativePath(file)
        
        if (!automatedCheckService.shouldAnalyzeFile(relativePath)) {
            logger.debug("Skipping analysis for excluded file: $relativePath")
            return
        }
        
        logger.info("C# file saved, triggering automated analysis: $relativePath")
        
        // Mark file as changed for cache invalidation
        automatedCheckService.markFileChanged(relativePath)
        
        // Trigger automated analysis
        automatedCheckService.triggerAutomatedAnalysis("File saved: $relativePath")
    }
    
    /**
     * Check if the file should be processed (is a C# file)
     */
    private fun shouldProcessFile(file: VirtualFile): Boolean {
        return file.extension?.lowercase() == "cs" && 
               !file.isDirectory && 
               file.isInLocalFileSystem
    }
    
    /**
     * Get relative path from project root
     */
    private fun getRelativePath(file: VirtualFile): String {
        val projectBasePath = project.basePath ?: return file.path
        return file.path.removePrefix("$projectBasePath/")
    }
}