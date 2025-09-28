package com.serb00.dependencyanalyzer.models

data class DependencyNode(
    val name: String,
    val fullName: String,
    val dependencies: List<String> = emptyList(),
    val isCircular: Boolean = false,
    val details: List<DependencyDetail> = emptyList()
)

data class DependencyDetail(
    val targetName: String,
    val reasons: List<String>
)
