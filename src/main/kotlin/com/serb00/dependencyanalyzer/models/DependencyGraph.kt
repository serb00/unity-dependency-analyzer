package com.serb00.dependencyanalyzer.models

data class DependencyGraph(
    val nodes: Map<String, DependencyNode>,
    val circularDependencies: Set<Pair<String, String>>,
    val analysisType: AnalysisType
)
