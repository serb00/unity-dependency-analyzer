package com.serb00.dependencyanalyzer.services

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.GlobalSearchScope
import com.serb00.dependencyanalyzer.models.AnalysisType
import com.serb00.dependencyanalyzer.models.DependencyDetail
import com.serb00.dependencyanalyzer.models.DependencyGraph
import com.serb00.dependencyanalyzer.models.DependencyNode
import com.serb00.dependencyanalyzer.utils.CircularDependencyDetector
import com.serb00.dependencyanalyzer.utils.GraphvizExporter
import java.util.regex.Pattern

/**
 * Core service for analyzing Unity C# dependencies
 * Ports the analysis algorithms from Python analyze_dependencies.py
 */
@Service(Service.Level.PROJECT)
class DependencyAnalyzerService(private val project: Project) {
    
    private val logger = thisLogger()
    private val psiManager = PsiManager.getInstance(project)
    
    /**
     * Analyze dependencies based on the specified type
     */
    fun analyzeDependencies(analysisType: AnalysisType): DependencyGraph {
        return when (analysisType) {
            AnalysisType.NAMESPACE -> analyzeNamespaceDependencies()
            AnalysisType.CLASS -> analyzeClassDependencies()
        }
    }
    
    /**
     * Analyze dependencies for multiple analysis types and merge results
     */
    fun analyzeDependencies(analysisTypes: Set<AnalysisType>): List<DependencyGraph> {
        println("DEBUG: Running multi-analysis with types: $analysisTypes")
        
        if (analysisTypes.isEmpty()) {
            println("DEBUG: No analysis types selected, returning empty list")
            return emptyList()
        }
        
        val results = mutableListOf<DependencyGraph>()
        
        analysisTypes.forEach { analysisType ->
            println("DEBUG: Running analysis for type: $analysisType")
            val result = analyzeDependencies(analysisType)
            results.add(result)
            println("DEBUG: Completed analysis for $analysisType - found ${result.nodes.size} nodes, ${result.circularDependencies.size} circular deps")
        }
        
        return results
    }
    
    // Cache for graphs to avoid recomputation
    private val graphCache = mutableMapOf<AnalysisType, DependencyGraph>()
    
    /**
     * Get or create a cached graph for the specified analysis type
     */
    fun getOrCreateGraph(analysisType: AnalysisType): DependencyGraph {
        return graphCache.getOrPut(analysisType) {
            analyzeDependencies(analysisType)
        }
    }
    
    /**
     * Clear the graph cache to force reanalysis
     */
    fun clearCache() {
        graphCache.clear()
    }
    
    /**
     * Export dependency graph to Graphviz DOT format and copy to clipboard
     */
    fun exportToGraphviz(analysisType: AnalysisType): Boolean {
        val graph = getOrCreateGraph(analysisType)
        return GraphvizExporter.exportToClipboard(graph, analysisType)
    }
    
    /**
     * Get all C# files in the project
     * This method must be called from within a ReadAction to avoid EDT violations
     */
    private fun getAllCSharpFiles(): Collection<PsiFile> {
        return ReadAction.compute<Collection<PsiFile>, Exception> {
            try {
                val scope = GlobalSearchScope.projectScope(project)
                val fileTypeRegistry = FileTypeRegistry.getInstance()
                val csharpFileType = fileTypeRegistry.getFileTypeByExtension("cs")
                val virtualFiles = FileTypeIndex.getFiles(csharpFileType, scope)
                virtualFiles.mapNotNull { virtualFile ->
                    try {
                        psiManager.findFile(virtualFile)
                    } catch (e: Exception) {
                        logger.warn("Failed to process file: ${virtualFile.path}", e)
                        null
                    }
                }
            } catch (e: Exception) {
                logger.error("Failed to get C# files", e)
                emptyList()
            }
        }
    }
    
    /**
     * Remove comments from C# code content
     */
    private fun removeComments(content: String): String {
        val result = StringBuilder()
        var i = 0
        var inSingleLineComment = false
        var inMultiLineComment = false
        var inString = false
        var inChar = false
        
        while (i < content.length) {
            val current = content[i]
            val next = if (i + 1 < content.length) content[i + 1] else '\u0000'
            
            when {
                // Handle string literals
                current == '"' && !inChar && !inSingleLineComment && !inMultiLineComment -> {
                    if (!inString || (i > 0 && content[i - 1] != '\\')) {
                        inString = !inString
                    }
                    result.append(current)
                }
                // Handle character literals
                current == '\'' && !inString && !inSingleLineComment && !inMultiLineComment -> {
                    if (!inChar || (i > 0 && content[i - 1] != '\\')) {
                        inChar = !inChar
                    }
                    result.append(current)
                }
                // Handle single-line comments
                current == '/' && next == '/' && !inString && !inChar && !inMultiLineComment -> {
                    inSingleLineComment = true
                    i++ // Skip the second '/'
                }
                // Handle multi-line comments start
                current == '/' && next == '*' && !inString && !inChar && !inSingleLineComment -> {
                    inMultiLineComment = true
                    i++ // Skip the '*'
                }
                // Handle multi-line comments end
                current == '*' && next == '/' && inMultiLineComment -> {
                    inMultiLineComment = false
                    i++ // Skip the '/'
                }
                // Handle newlines (end single-line comments)
                current == '\n' || current == '\r' -> {
                    inSingleLineComment = false
                    result.append(current)
                }
                // Add non-comment content
                !inSingleLineComment && !inMultiLineComment -> {
                    result.append(current)
                }
            }
            i++
        }
        
        return result.toString()
    }
    
    /**
     * Extract namespace from C# file content
     */
    private fun extractNamespace(content: String): String? {
        val cleanContent = removeComments(content)
        val namespacePattern = Pattern.compile("^namespace\\s+([\\w.]+)", Pattern.MULTILINE)
        val matcher = namespacePattern.matcher(cleanContent)
        return if (matcher.find()) matcher.group(1) else null
    }
    
    /**
     * Extract using statements from C# file content
     */
    private fun extractUsingStatements(content: String): List<Pair<String, Int>> {
        val cleanContent = removeComments(content)
        val usings = mutableListOf<Pair<String, Int>>()
        
        val lines = cleanContent.split('\n')
        lines.forEachIndexed { index, line ->
            val usingMatcher = Pattern.compile("^\\s*using\\s+([\\w.]+);").matcher(line.trim())
            if (usingMatcher.find()) {
                val namespace = usingMatcher.group(1)
                if (!namespace.startsWith("System") && 
                    !namespace.startsWith("Unity") && 
                    !namespace.startsWith("UnityEngine")) {
                    usings.add(Pair(namespace, index + 1))
                }
            }
        }
        
        return usings
    }
    
    /**
     * Analyze namespace-level dependencies
     * Ported from Python lines 134-173
     */
    private fun analyzeNamespaceDependencies(): DependencyGraph {
        val dependencies = mutableMapOf<String, List<String>>()
        val dependencyDetails = mutableMapOf<String, List<DependencyDetail>>()
        val namespaceUsings = mutableMapOf<String, MutableMap<String, MutableList<String>>>()
        
        // First pass: collect all using statements with file locations
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val namespace = extractNamespace(content) ?: continue
            val virtualFile = file.virtualFile
            val relativePath = virtualFile?.path?.removePrefix(project.basePath + "/") ?: virtualFile?.name ?: "unknown"
            
            val usings = extractUsingStatements(content)
            for ((targetNamespace, lineNum) in usings) {
                if (targetNamespace != namespace) {
                    namespaceUsings.getOrPut(namespace) { mutableMapOf() }
                        .getOrPut(targetNamespace) { mutableListOf() }
                        .add("$relativePath:$lineNum")
                }
            }
        }
        
        // Build dependencies and details
        for ((namespace, targets) in namespaceUsings) {
            if (targets.isNotEmpty()) {
                dependencies[namespace] = targets.keys.toList()
                dependencyDetails[namespace] = targets.map { (target, files) ->
                    DependencyDetail(target, files)
                }
            }
        }
        
        // Create nodes with details
        val circularDeps = CircularDependencyDetector.findCircularDependencies(dependencies)
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        
        val nodes = dependencies.mapValues { (name, deps) ->
            DependencyNode(
                name = name.split('.').lastOrNull() ?: name,
                fullName = name,
                dependencies = deps,
                isCircular = name in circularNodes,
                details = dependencyDetails[name] ?: emptyList()
            )
        }
        
        return DependencyGraph(nodes, circularDeps, AnalysisType.NAMESPACE)
    }
    
    /**
     * Data class to represent a class definition with its boundaries
     */
    private data class ClassDefinition(
        val name: String,
        val fullName: String,
        val namespace: String,
        val startLine: Int,
        val endLine: Int,
        val content: List<String>
    )
    
    /**
     * Extract class definitions with their scope boundaries from file content
     */
    private fun extractClassDefinitions(content: String, namespace: String): List<ClassDefinition> {
        val cleanContent = removeComments(content)
        val lines = cleanContent.split('\n')
        val classDefinitions = mutableListOf<ClassDefinition>()
        
        val classPatterns = listOf(
            "(?:public|internal|private)?\\s*(?:static\\s+)?(?:partial\\s+)?(?:abstract\\s+)?class\\s+(\\w+)",
            "(?:public|internal|private)?\\s*(?:static\\s+)?(?:partial\\s+)?(?:sealed\\s+)?class\\s+(\\w+)",
            "(?:public|internal|private)?\\s*struct\\s+(\\w+)",
            "(?:public|internal|private)?\\s*(?:static\\s+)?(?:partial\\s+)?(?:abstract\\s+)?(?:sealed\\s+)?class\\s+(\\w+)"
        )
        
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.isEmpty() || line.startsWith("//")) continue
            
            for (pattern in classPatterns) {
                val matcher = Pattern.compile(pattern).matcher(line)
                if (matcher.find()) {
                    val className = matcher.group(1)
                    
                    // Check if this is a nested class by looking for enclosing braces
                    var isNested = false
                    var braceBalance = 0
                    for (j in (i - 1) downTo maxOf(0, i - 50)) {
                        val prevLine = lines[j].trim()
                        if (prevLine.isEmpty() || prevLine.startsWith("//")) continue
                        
                        if (Pattern.compile("\\b(?:class|struct)\\s+\\w+").matcher(prevLine).find()) {
                            // Count braces between previous class and current line
                            for (k in j until i) {
                                val lineToCheck = lines[k]
                                braceBalance += lineToCheck.count { it == '{' } - lineToCheck.count { it == '}' }
                            }
                            
                            if (braceBalance > 0) {
                                isNested = true
                                break
                            } else {
                                break
                            }
                        }
                    }
                    
                    if (!isNested) {
                        // Find the end of this class by tracking braces
                        val startLine = i
                        var endLine = lines.size - 1
                        braceBalance = 0
                        var foundOpenBrace = false
                        
                        for (j in i until lines.size) {
                            val currentLine = lines[j]
                            val openBraces = currentLine.count { it == '{' }
                            val closeBraces = currentLine.count { it == '}' }
                            
                            braceBalance += openBraces - closeBraces
                            
                            if (openBraces > 0) foundOpenBrace = true
                            
                            if (foundOpenBrace && braceBalance == 0) {
                                endLine = j
                                break
                            }
                        }
                        
                        val classContent = lines.subList(startLine, minOf(endLine + 1, lines.size))
                        val fullClassName = "$namespace.$className"
                        
                        classDefinitions.add(ClassDefinition(
                            name = className,
                            fullName = fullClassName,
                            namespace = namespace,
                            startLine = startLine,
                            endLine = endLine,
                            content = classContent
                        ))
                    }
                    break
                }
            }
        }
        
        return classDefinitions
    }
    
    /**
     * Analyze class-level dependencies with scope-aware analysis
     * Ported from Python lines 175-331
     */
    private fun analyzeClassDependencies(): DependencyGraph {
        val dependencies = mutableMapOf<String, List<String>>()
        val dependencyDetails = mutableMapOf<String, List<DependencyDetail>>()
        val allClasses = mutableMapOf<String, Pair<String, String>>() // class_name -> (namespace, full_name)
        
        // First pass: collect all classes using scope-aware extraction
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val namespace = extractNamespace(content) ?: "Global"
            
            // Extract class definitions with their scope boundaries
            val classDefinitions = extractClassDefinitions(content, namespace)
            
            for (classDefinition in classDefinitions) {
                allClasses[classDefinition.name] = Pair(classDefinition.namespace, classDefinition.fullName)
            }
        }
        
        // Second pass: find dependencies using scope-aware analysis
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val cleanContent = removeComments(content)
            val namespace = extractNamespace(content) ?: "Global"
            val customUsings = extractUsingStatements(content).map { it.first }
            val relativePath = file.virtualFile?.path?.removePrefix(project.basePath + "/") ?: file.virtualFile?.name ?: "unknown"

            // Extract class definitions with their scope boundaries
            val classDefinitions = extractClassDefinitions(content, namespace)
            
            // For each class defined in this file, find its dependencies within its scope
            for (classDefinition in classDefinitions) {
                val fullClassName = classDefinition.fullName
                val classDeps = mutableListOf<String>()
                val classDepDetails = mutableMapOf<String, MutableList<String>>()
                
                // Look for references to other classes only within this class's scope
                for ((otherClassName, otherPair) in allClasses) {
                    val (otherNamespace, otherFullName) = otherPair
                    if (otherFullName == fullClassName) continue // Skip self-reference
                    
                    // Check namespace availability
                    if (otherNamespace != namespace &&
                        otherNamespace !in customUsings &&
                        otherNamespace != "Global") {
                        continue
                    }
                    
                    // Define patterns with descriptions
                    val classUsagePatterns = listOf(
                        ":\\s*${Pattern.quote(otherClassName)}" to "inheritance",
                        ":\\s*.*,\\s*${Pattern.quote(otherClassName)}" to "interface implementation",
                        "(?:public|private|protected|internal)\\s+${Pattern.quote(otherClassName)}\\s+\\w+" to "field declaration",
                        "<${Pattern.quote(otherClassName)}>" to "generic type parameter",
                        "RefRW<${Pattern.quote(otherClassName)}>" to "ECS component reference (RefRW)",
                        "RefRO<${Pattern.quote(otherClassName)}>" to "ECS component reference (RefRO)",
                        "SystemAPI\\..*<.*${Pattern.quote(otherClassName)}.*>" to "SystemAPI call",
                        "new\\s+${Pattern.quote(otherClassName)}\\s*[\\(\\{]" to "object instantiation",
                        "${Pattern.quote(otherClassName)}\\.\\w+" to "static member access",
                        "GetComponent<${Pattern.quote(otherClassName)}>" to "GetComponent call",
                        "HasComponent<${Pattern.quote(otherClassName)}>" to "HasComponent call",
                        "typeof\\(${Pattern.quote(otherClassName)}\\)" to "typeof reference",
                        "\\[UpdateBefore\\(typeof\\(${Pattern.quote(otherClassName)}\\)\\)\\]" to "UpdateBefore dependency",
                        "\\[UpdateAfter\\(typeof\\(${Pattern.quote(otherClassName)}\\)\\)\\]" to "UpdateAfter dependency",
                        "\\b${Pattern.quote(otherClassName)}\\b" to "general reference"
                    )
                    
                    var foundReferences = false
                    // Only search within this class's content, not the entire file
                    classDefinition.content.forEachIndexed { relativeLineNum, line ->
                        val absoluteLineNum = classDefinition.startLine + relativeLineNum
                        for ((pattern, description) in classUsagePatterns) {
                            if (Pattern.compile(pattern).matcher(line).find()) {
                                val reason = "$description ($relativePath:${absoluteLineNum + 1})"
                                classDepDetails.getOrPut(otherFullName) { mutableListOf() }.add(reason)
                                foundReferences = true
                                break
                            }
                        }
                    }
                    
                    if (foundReferences) {
                        classDeps.add(otherFullName)
                    }
                }
                
                if (classDeps.isNotEmpty()) {
                    dependencies[fullClassName] = classDeps.distinct()
                    dependencyDetails[fullClassName] = classDepDetails.map { (target, reasons) ->
                        DependencyDetail(target, reasons.distinct())
                    }
                }
            }
        }
        
        // Create nodes with details
        val circularDeps = CircularDependencyDetector.findCircularDependencies(dependencies)
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        
        val nodes = dependencies.mapValues { (name, deps) ->
            DependencyNode(
                name = name.split('.').lastOrNull() ?: name,
                fullName = name,
                dependencies = deps,
                isCircular = name in circularNodes,
                details = dependencyDetails[name] ?: emptyList()
            )
        }
        
        return DependencyGraph(nodes, circularDeps, AnalysisType.CLASS)
    }
    
    
    companion object {
        fun getInstance(project: Project): DependencyAnalyzerService {
            return project.getService(DependencyAnalyzerService::class.java)
        }
    }
}