package com.serb00.dependencyanalyzer.listeners

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.vfs.VirtualFileManager

/**
 * Project startup activity that initializes file monitoring for automated checks
 */
class ProjectStartupActivity : ProjectActivity {
    
    private val logger = thisLogger()
    
    override suspend fun execute(project: Project) {
        logger.info("Initializing Unity Dependency Analyzer for project: ${project.name}")
        
        // Register file save listener for automated checks
        val fileSaveListener = FileSaveListener(project)
        VirtualFileManager.getInstance().addVirtualFileListener(fileSaveListener, project)
        
        logger.info("File save monitoring enabled for Unity Dependency Analyzer")
    }
}