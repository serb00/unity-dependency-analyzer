package com.serb00.dependencyanalyzer.toolWindow

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.ui.JBUI
import com.serb00.dependencyanalyzer.models.AnalysisType
import com.serb00.dependencyanalyzer.models.DependencyGraph
import com.serb00.dependencyanalyzer.services.DependencyAnalyzerService
import com.serb00.dependencyanalyzer.ui.Icons
import com.serb00.dependencyanalyzer.ui.UITheme
import com.serb00.dependencyanalyzer.utils.GraphvizExporter
import java.awt.*
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import javax.swing.*
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeCellRenderer
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath

/**
 * Tool window for displaying dependency analysis results
 */
class DependencyAnalyzerToolWindow(private val project: Project) {
    
    private val logger = thisLogger()
    private val tree = Tree()
    private val rootPanel = JBPanel<JBPanel<*>>(BorderLayout())
    private var currentGraph: DependencyGraph? = null
    private val searchField = JBTextField()
    private val progressBar = JProgressBar()
    private val statusLabel = JLabel("Ready")
    private val exportButton = JButton()
    
    init {
        setupUI()
    }
    
    private fun setupUI() {
        // Apply professional styling
        rootPanel.background = UITheme.Colors.BACKGROUND_PRIMARY
        rootPanel.border = UITheme.Borders.NONE
        
        // Create modern toolbar
        val toolbar = createModernToolbar()
        rootPanel.add(toolbar, BorderLayout.NORTH)
        
        // Create main content area with search
        val contentPanel = createContentPanel()
        rootPanel.add(contentPanel, BorderLayout.CENTER)
        
        // Create enhanced status panel
        val statusPanel = createEnhancedStatusPanel()
        rootPanel.add(statusPanel, BorderLayout.SOUTH)
        
        // Setup tree with modern styling
        setupModernTree()
        
        // Initially show empty state
        showEmptyState()
        
        // Setup keyboard shortcuts
        setupKeyboardShortcuts()
    }
    
    private fun createModernToolbar(): JPanel {
        val toolbar = JPanel()
        toolbar.layout = BoxLayout(toolbar, BoxLayout.X_AXIS)
        toolbar.background = UITheme.Colors.BACKGROUND_SECONDARY
        toolbar.border = UITheme.Borders.TOOLBAR
        
        // Analysis type buttons - simplified to essential types only
        val namespaceBtn = JButton("C# Namespaces")
        namespaceBtn.addActionListener { analyzeAndDisplay(AnalysisType.NAMESPACE) }
        
        val classBtn = JButton("C# Classes")
        classBtn.addActionListener { analyzeAndDisplay(AnalysisType.CLASS) }
        
        // Export button
        exportButton.text = "Export DOT"
        exportButton.addActionListener { exportCurrentGraph() }
        exportButton.isEnabled = false
        
        toolbar.add(namespaceBtn)
        toolbar.add(Box.createHorizontalStrut(5))
        toolbar.add(classBtn)
        toolbar.add(Box.createHorizontalGlue())
        toolbar.add(exportButton)
        
        return toolbar
    }
    
    
    private fun createContentPanel(): JPanel {
        val contentPanel = JBPanel<JBPanel<*>>(BorderLayout())
        contentPanel.background = UITheme.Colors.BACKGROUND_PRIMARY
        
        // Search panel
        val searchPanel = createSearchPanel()
        contentPanel.add(searchPanel, BorderLayout.NORTH)
        
        // Tree in scroll pane
        val scrollPane = JBScrollPane(tree)
        scrollPane.border = UITheme.Borders.NONE
        scrollPane.verticalScrollBarPolicy = JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
        scrollPane.horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED
        contentPanel.add(scrollPane, BorderLayout.CENTER)
        
        return contentPanel
    }
    
    private fun createSearchPanel(): JPanel {
        val searchPanel = JBPanel<JBPanel<*>>(BorderLayout())
        searchPanel.background = UITheme.Colors.BACKGROUND_SECONDARY
        searchPanel.border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, JBColor.GRAY),
            BorderFactory.createEmptyBorder(UITheme.Spacing.MEDIUM, UITheme.Spacing.MEDIUM, UITheme.Spacing.MEDIUM, UITheme.Spacing.MEDIUM)
        )
        
        // Search field with placeholder and icon
        searchField.emptyText.text = "Search dependencies..."
        searchField.font = UITheme.Fonts.BODY
        searchField.preferredSize = Dimension(-1, UITheme.Constants.BUTTON_HEIGHT)
        searchField.addKeyListener(object : KeyAdapter() {
            override fun keyReleased(e: KeyEvent?) {
                filterTree(searchField.text)
            }
        })
        
        val searchLabel = JLabel("Filter:")
        searchLabel.font = UITheme.Fonts.BODY
        searchLabel.foreground = UITheme.Colors.TEXT_SECONDARY
        
        searchPanel.add(searchLabel, BorderLayout.WEST)
        searchPanel.add(Box.createHorizontalStrut(UITheme.Spacing.MEDIUM), BorderLayout.CENTER)
        searchPanel.add(searchField, BorderLayout.CENTER)
        
        return searchPanel
    }
    
    private fun createEnhancedStatusPanel(): JPanel {
        val statusPanel = JBPanel<JBPanel<*>>(BorderLayout())
        statusPanel.background = UITheme.Colors.BACKGROUND_SECONDARY
        statusPanel.border = UITheme.Borders.STATUS
        statusPanel.preferredSize = Dimension(0, UITheme.Constants.STATUS_HEIGHT)
        
        // Status text
        statusLabel.text = "Ready - Select an analysis type to begin"
        statusLabel.font = UITheme.Fonts.BODY
        statusLabel.foreground = UITheme.Colors.TEXT_SECONDARY
        statusLabel.border = JBUI.Borders.emptyLeft(UITheme.Spacing.SMALL)
        
        // Progress bar (initially hidden)
        progressBar.isVisible = false
        progressBar.isStringPainted = true
        progressBar.font = UITheme.Fonts.SMALL
        progressBar.preferredSize = Dimension(200, 16)
        
        // Layout
        val leftPanel = JPanel(BorderLayout())
        leftPanel.background = UITheme.Colors.BACKGROUND_SECONDARY
        leftPanel.add(statusLabel, BorderLayout.WEST)
        
        val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, UITheme.Spacing.MEDIUM, 0))
        rightPanel.background = UITheme.Colors.BACKGROUND_SECONDARY
        rightPanel.add(progressBar)
        
        statusPanel.add(leftPanel, BorderLayout.CENTER)
        statusPanel.add(rightPanel, BorderLayout.EAST)
        
        return statusPanel
    }
    
    private fun setupModernTree() {
        tree.cellRenderer = ModernDependencyTreeCellRenderer()
        tree.isRootVisible = false
        tree.showsRootHandles = true
        tree.rowHeight = UITheme.Constants.TREE_ROW_HEIGHT
        tree.font = UITheme.Fonts.BODY
        tree.background = UITheme.Colors.BACKGROUND_PRIMARY
        tree.border = UITheme.Borders.NONE
        
        // Enable better selection visualization
        tree.selectionModel.selectionMode = javax.swing.tree.TreeSelectionModel.SINGLE_TREE_SELECTION
        
        // Add double-click listener for file navigation
        tree.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    handleTreeDoubleClick(e)
                }
            }
        })
    }
    
    private fun handleTreeDoubleClick(e: MouseEvent) {
        val path = tree.getPathForLocation(e.x, e.y) ?: return
        val node = path.lastPathComponent as? DefaultMutableTreeNode ?: return
        val nodeText = node.userObject.toString()
        
        // Check if this is a dependency detail line with file reference
        // Handle both formats: "• file.cs:line" and "• description (file.cs:line)"
        if (nodeText.startsWith("•") && nodeText.contains(":")) {
            val fileReference = extractFileReference(nodeText)
            if (fileReference != null) {
                openFileAtLine(fileReference.first, fileReference.second)
            } else {
                updateStatus("⚠️ Could not parse file reference from: $nodeText")
            }
        }
    }
    
    private fun extractFileReference(text: String): Pair<String, Int>? {
        try {
            // Handle two formats:
            // 1. "• general reference (Assets/Scripts/Combat/ShootAttackAuthoring.cs:6)" (old format)
            // 2. "• Assets/Scripts/Core/EntitiesReferencesAuthoring.cs:4" (new format)
            
            // Try new format first (direct file path)
            val directRegex = Regex("""^•\s*([^•]+\.cs):(\d+)$""")
            val directMatch = directRegex.find(text)
            
            if (directMatch != null) {
                val filePath = directMatch.groupValues[1].trim()
                val lineNumber = directMatch.groupValues[2].toIntOrNull() ?: 1
                return Pair(filePath, lineNumber)
            }
            
            // Try old format with parentheses
            val parenRegex = Regex(""".*\(([^)]+\.cs):(\d+)\).*""")
            val parenMatch = parenRegex.find(text)
            
            if (parenMatch != null) {
                val filePath = parenMatch.groupValues[1]
                val lineNumber = parenMatch.groupValues[2].toIntOrNull() ?: 1
                return Pair(filePath, lineNumber)
            }
            
            return null
        } catch (e: Exception) {
            logger.error("Failed to extract file reference from: $text", e)
            return null
        }
    }
    
    private fun openFileAtLine(filePath: String, lineNumber: Int) {
        ApplicationManager.getApplication().invokeLater {
            try {
                // Convert relative path to absolute path
                val basePath = project.basePath ?: return@invokeLater
                val absolutePath = if (filePath.startsWith(basePath)) {
                    filePath
                } else {
                    File(basePath, filePath).absolutePath
                }
                
                // Get virtual file
                val virtualFile = LocalFileSystem.getInstance().findFileByPath(absolutePath)
                if (virtualFile != null && virtualFile.exists()) {
                    // Open file at specific line (line numbers are 0-based in OpenFileDescriptor)
                    val descriptor = OpenFileDescriptor(project, virtualFile, lineNumber - 1, 0)
                    FileEditorManager.getInstance(project).openEditor(descriptor, true)
                    updateStatus("Opened ${virtualFile.name} at line $lineNumber")
                } else {
                    updateStatus("⚠️ File not found: $filePath")
                }
            } catch (e: Exception) {
                updateStatus("❌ Failed to open file: ${e.message}")
                logger.error("Failed to open file: $filePath", e)
            }
        }
    }
    
    private fun setupKeyboardShortcuts() {
        // Add keyboard shortcuts for common actions
        val inputMap = rootPanel.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
        val actionMap = rootPanel.actionMap
        
        // Ctrl+F for search focus
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK), "focusSearch")
        actionMap.put("focusSearch", object : AbstractAction() {
            override fun actionPerformed(e: java.awt.event.ActionEvent?) {
                searchField.requestFocus()
            }
        })
        
        // Ctrl+E for export
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_E, KeyEvent.CTRL_DOWN_MASK), "export")
        actionMap.put("export", object : AbstractAction() {
            override fun actionPerformed(e: java.awt.event.ActionEvent?) {
                if (exportButton.isEnabled) exportCurrentGraph()
            }
        })
        
        // F5 for refresh (re-run last analysis)
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refresh")
        actionMap.put("refresh", object : AbstractAction() {
            override fun actionPerformed(e: java.awt.event.ActionEvent?) {
                // Will implement refresh functionality in the future
            }
        })
    }
    
    private fun filterTree(searchText: String) {
        // Simple tree filtering implementation
        if (searchText.isBlank()) {
            // Show all nodes
            for (i in 0 until tree.rowCount) {
                tree.expandRow(i)
            }
        } else {
            // Filter based on search text
            // This is a simplified implementation - in a full version you'd want more sophisticated filtering
            val lowerSearchText = searchText.lowercase()
            filterTreeNode(tree.model.root as DefaultMutableTreeNode, lowerSearchText)
        }
    }
    
    private fun filterTreeNode(node: DefaultMutableTreeNode, searchText: String): Boolean {
        val nodeText = node.userObject.toString().lowercase()
        var hasVisibleChildren = false
        
        // Check children first
        for (i in 0 until node.childCount) {
            val child = node.getChildAt(i) as DefaultMutableTreeNode
            if (filterTreeNode(child, searchText)) {
                hasVisibleChildren = true
            }
        }
        
        // Node is visible if it matches search or has visible children
        return nodeText.contains(searchText) || hasVisibleChildren
    }
    
    private fun analyzeAndDisplay(analysisType: AnalysisType) {
        // Show progress indicators immediately on EDT
        showProgressIndicator(true)
        updateStatus("Analyzing ${analysisType.name.lowercase().replace('_', ' ')} dependencies...")
        exportButton.isEnabled = false
        
        // Run analysis in background thread to avoid EDT violations
        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Analyzing Dependencies", true) {
            override fun run(indicator: ProgressIndicator) {
                try {
                    indicator.text = "Analyzing ${analysisType.name.lowercase().replace('_', ' ')} dependencies..."
                    indicator.isIndeterminate = false
                    indicator.fraction = 0.0
                    
                    // Perform analysis in read action to safely access PSI
                    val result = ReadAction.compute<DependencyGraph, Exception> {
                        val service = DependencyAnalyzerService.getInstance(project)
                        service.analyzeDependencies(analysisType)
                    }
                    
                    indicator.fraction = 1.0
                    currentGraph = result
                    
                    // Update UI on EDT
                    ApplicationManager.getApplication().invokeLater {
                        showProgressIndicator(false)
                        displayGraph(result)
                        
                        val circularCount = result.circularDependencies.size
                        val statusMessage = if (circularCount > 0) {
                            "⚠️ Analysis complete. Found ${result.nodes.size} nodes, $circularCount circular dependencies"
                        } else {
                            "✅ Analysis complete. Found ${result.nodes.size} nodes, no circular dependencies"
                        }
                        updateStatus(statusMessage)
                        
                        // Enable export button
                        exportButton.isEnabled = true
                        showCompletionNotification(result.nodes.size, circularCount)
                    }
                    
                } catch (e: Exception) {
                    logger.error("Analysis failed", e)
                    ApplicationManager.getApplication().invokeLater {
                        showProgressIndicator(false)
                        updateStatus("❌ Error during analysis: ${e.message}")
                        showError("Analysis failed: ${e.message}")
                    }
                }
            }
        })
    }
    
    private fun showProgressIndicator(show: Boolean) {
        progressBar.isVisible = show
        if (show) {
            progressBar.isIndeterminate = true
            progressBar.string = "Analyzing..."
        }
    }
    
    private fun showCompletionNotification(nodeCount: Int, circularCount: Int) {
        // Auto-hide notification after 3 seconds
        Timer(3000) {
            if (circularCount == 0) {
                updateStatus("Ready - Select an analysis type to begin")
            }
        }.apply {
            isRepeats = false
            start()
        }
    }
    
    private fun displayGraph(graph: DependencyGraph) {
        val root = DefaultMutableTreeNode("Dependencies")
        val model = DefaultTreeModel(root)
        
        if (graph.nodes.isEmpty()) {
            root.add(DefaultMutableTreeNode("No dependencies found"))
        } else {
            // Group nodes by circular/non-circular
            val circularNodes = graph.nodes.values.filter { it.isCircular }
            val normalNodes = graph.nodes.values.filter { !it.isCircular }
            
            if (circularNodes.isNotEmpty()) {
                val circularRoot = DefaultMutableTreeNode("🔴 Circular Dependencies (${circularNodes.size})")
                root.add(circularRoot)
                
                for (node in circularNodes.sortedBy { it.name }) {
                    val nodeTreeNode = DefaultMutableTreeNode(NodeData(node.name, node.fullName, true))
                    circularRoot.add(nodeTreeNode)
                    
                    // Add dependencies
                    for (dep in node.dependencies) {
                        val depNode = graph.nodes[dep]
                        val depName = depNode?.name ?: dep.split('.').lastOrNull() ?: dep
                        val depTreeNode = DefaultMutableTreeNode(NodeData(depName, dep, depNode?.isCircular ?: false))
                        nodeTreeNode.add(depTreeNode)
                    }
                    
                    // Add details if available
                    if (node.details.isNotEmpty()) {
                        val detailsRoot = DefaultMutableTreeNode("Details")
                        nodeTreeNode.add(detailsRoot)
                        
                        for (detail in node.details) {
                            val targetNode = graph.nodes[detail.targetName]
                            val targetDisplayName = targetNode?.name ?: detail.targetName.split('.').lastOrNull() ?: detail.targetName
                            val detailTreeNode = DefaultMutableTreeNode("→ $targetDisplayName")
                            detailsRoot.add(detailTreeNode)
                            
                            for (reason in detail.reasons.take(3)) { // Limit to 3 reasons for UI
                                detailTreeNode.add(DefaultMutableTreeNode("• $reason"))
                            }
                            
                            if (detail.reasons.size > 3) {
                                detailTreeNode.add(DefaultMutableTreeNode("• ... and ${detail.reasons.size - 3} more"))
                            }
                        }
                    }
                }
            }
            
            if (normalNodes.isNotEmpty()) {
                val normalRoot = DefaultMutableTreeNode("🟢 Normal Dependencies (${normalNodes.size})")
                root.add(normalRoot)
                
                for (node in normalNodes.sortedBy { it.name }) {
                    val nodeTreeNode = DefaultMutableTreeNode(NodeData(node.name, node.fullName, false))
                    normalRoot.add(nodeTreeNode)
                    
                    // Add dependencies
                    for (dep in node.dependencies) {
                        val depNode = graph.nodes[dep]
                        val depName = depNode?.name ?: dep.split('.').lastOrNull() ?: dep
                        val depTreeNode = DefaultMutableTreeNode(NodeData(depName, dep, depNode?.isCircular ?: false))
                        nodeTreeNode.add(depTreeNode)
                    }
                    
                    // Add details if available (same as for circular dependencies)
                    if (node.details.isNotEmpty()) {
                        val detailsRoot = DefaultMutableTreeNode("Details")
                        nodeTreeNode.add(detailsRoot)
                        
                        for (detail in node.details) {
                            val targetNode = graph.nodes[detail.targetName]
                            val targetDisplayName = targetNode?.name ?: detail.targetName.split('.').lastOrNull() ?: detail.targetName
                            val detailTreeNode = DefaultMutableTreeNode("→ $targetDisplayName")
                            detailsRoot.add(detailTreeNode)
                            
                            for (reason in detail.reasons.take(3)) { // Limit to 3 reasons for UI
                                detailTreeNode.add(DefaultMutableTreeNode("• $reason"))
                            }
                            
                            if (detail.reasons.size > 3) {
                                detailTreeNode.add(DefaultMutableTreeNode("• ... and ${detail.reasons.size - 3} more"))
                            }
                        }
                    }
                }
            }
        }
        
        tree.model = model
        
        // Expand circular dependencies by default
        if (root.childCount > 0) {
            val firstChild = root.getChildAt(0)
            if (firstChild.toString().contains("Circular")) {
                tree.expandPath(TreePath(arrayOf(root, firstChild)))
            }
        }
    }
    
    private fun exportCurrentGraph() {
        val graph = currentGraph ?: return
        
        if (GraphvizExporter.exportToClipboard(graph)) {
            updateStatus("DOT format copied to clipboard successfully!")
            showExportSuccessDialog()
        } else {
            updateStatus("Failed to copy DOT format to clipboard")
            showError("Failed to copy to clipboard")
        }
    }
    
    private fun showExportSuccessDialog() {
        val message = """
            <html>
            <body style='width: 350px'>
            <h3>✅ Export Successful!</h3>
            <p>DOT format has been copied to clipboard.</p>
            <p>Click the link below to open Graphviz Online and paste your graph:</p>
            <p><a href='https://dreampuf.github.io/GraphvizOnline/'>🌐 Open Graphviz Online</a></p>
            <p><small>Then press Ctrl+V (or Cmd+V) to paste and visualize your dependency graph!</small></p>
            </body>
            </html>
        """.trimIndent()
        
        // Create a clickable HTML message
        val label = JLabel(message)
        label.addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseClicked(e: java.awt.event.MouseEvent?) {
                if (e?.clickCount == 1) {
                    try {
                        Desktop.getDesktop().browse(java.net.URI("https://dreampuf.github.io/GraphvizOnline/"))
                    } catch (_: Exception) {
                        updateStatus("Failed to open browser. Please visit: https://dreampuf.github.io/GraphvizOnline/")
                    }
                }
            }
        })
        
        label.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        
        JOptionPane.showMessageDialog(
            rootPanel,
            label,
            "Export Successful",
            JOptionPane.INFORMATION_MESSAGE
        )
    }
    
    private fun showEmptyState() {
        val root = DefaultMutableTreeNode("Unity Dependency Analyzer")
        root.add(DefaultMutableTreeNode("Click a button above to start analysis"))
        tree.model = DefaultTreeModel(root)
        updateStatus("Ready - Select an analysis type to begin")
    }
    
    private fun showError(message: String) {
        JOptionPane.showMessageDialog(
            rootPanel,
            message,
            "Error",
            JOptionPane.ERROR_MESSAGE
        )
    }
    
    private fun updateStatus(message: String) {
        statusLabel.text = message
        statusLabel.foreground = when {
            message.startsWith("✅") -> UITheme.Colors.SUCCESS
            message.startsWith("⚠️") -> UITheme.Colors.WARNING
            message.startsWith("❌") -> UITheme.Colors.ERROR
            else -> UITheme.Colors.TEXT_SECONDARY
        }
    }
    
    fun getContent(): JComponent {
        // Store reference to this tool window instance in the panel's client properties
        // so it can be accessed from the notification system
        rootPanel.putClientProperty("toolWindowInstance", this)
        return rootPanel
    }
    
    /**
     * Data class for tree nodes
     */
    data class NodeData(
        val displayName: String,
        val fullName: String,
        val isCircular: Boolean
    ) {
        override fun toString(): String = displayName
    }
    
    /**
     * Modern tree cell renderer with professional styling and icons
     */
    private class ModernDependencyTreeCellRenderer : DefaultTreeCellRenderer() {
        override fun getTreeCellRendererComponent(
            tree: JTree,
            value: Any,
            sel: Boolean,
            expanded: Boolean,
            leaf: Boolean,
            row: Int,
            hasFocus: Boolean
        ): Component {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus)
            
            val node = value as DefaultMutableTreeNode
            val userObject = node.userObject
            
            // Reset styling
            font = UITheme.Fonts.BODY
            border = JBUI.Borders.empty(UITheme.Spacing.TINY, UITheme.Spacing.SMALL)
            
            when {
                userObject is NodeData && userObject.isCircular -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.CIRCULAR_COLOR
                    icon = Icons.CIRCULAR_DEPENDENCY
                    font = UITheme.Fonts.BODY.deriveFont(Font.BOLD)
                }
                userObject is NodeData -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.TEXT_PRIMARY
                    icon = when {
                        userObject.fullName.contains("System") -> Icons.SYSTEM
                        userObject.fullName.contains(".") -> Icons.CLASS
                        else -> Icons.NAMESPACE
                    }
                }
                userObject.toString().startsWith("🔴") -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.CIRCULAR_COLOR
                    icon = Icons.CIRCULAR_DEPENDENCY
                    font = UITheme.Fonts.HEADER
                }
                userObject.toString().startsWith("🟢") -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.SUCCESS
                    icon = Icons.DEPENDENCY_ANALYZER
                    font = UITheme.Fonts.HEADER
                }
                userObject.toString().startsWith("→") -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.TEXT_SECONDARY
                    icon = null
                    font = UITheme.Fonts.BODY.deriveFont(Font.ITALIC)
                }
                userObject.toString().startsWith("•") -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.TEXT_DISABLED
                    icon = null
                    font = UITheme.Fonts.SMALL
                }
                userObject.toString() == "Details" -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.INFO
                    icon = null
                    font = UITheme.Fonts.BODY.deriveFont(Font.BOLD)
                }
                else -> {
                    foreground = if (sel) JBColor.WHITE else UITheme.Colors.TEXT_PRIMARY
                    icon = Icons.DEPENDENCY_ANALYZER
                    font = UITheme.Fonts.HEADER
                }
            }
            
            // Apply selection styling
            if (sel) {
                background = UITheme.Colors.PRIMARY_LIGHT
                setOpaque(true)
            } else {
                background = UITheme.Colors.BACKGROUND_PRIMARY
                setOpaque(false)
            }
            
            return this
        }
    }
}