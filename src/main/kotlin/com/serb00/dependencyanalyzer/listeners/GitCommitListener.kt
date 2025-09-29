package com.serb00.dependencyanalyzer.listeners

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vcs.CheckinProjectPanel
import com.intellij.openapi.vcs.changes.CommitContext
import com.intellij.openapi.vcs.checkin.CheckinHandler
import com.intellij.openapi.vcs.checkin.CheckinHandlerFactory
import com.serb00.dependencyanalyzer.services.AutomatedCheckService
import com.serb00.dependencyanalyzer.settings.DependencyAnalyzerSettings

/**
 * Git commit listener for automated dependency analysis
 * Triggers analysis when commits are made if enabled in settings
 */
class GitCommitListener : CheckinHandlerFactory() {
    
    override fun createHandler(panel: CheckinProjectPanel, commitContext: CommitContext): CheckinHandler {
        return GitCommitHandler(panel.project)
    }
}

/**
 * Handles Git commit events for dependency analysis
 */
class GitCommitHandler(private val project: Project) : CheckinHandler() {
    
    private val logger = thisLogger()
    
    override fun checkinSuccessful() {
        val settings = DependencyAnalyzerSettings.getInstance()
        
        if (!settings.enableAutomatedChecks || !settings.runOnGitCommit) {
            logger.debug("Git commit analysis disabled, skipping")
            return
        }
        
        logger.info("Git commit detected, triggering dependency analysis")
        
        val automatedCheckService = AutomatedCheckService.getInstance(project)
        automatedCheckService.triggerAutomatedAnalysis("Git commit")
    }
}