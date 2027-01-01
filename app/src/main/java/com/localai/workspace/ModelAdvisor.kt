package com.localai.workspace

internal enum class ModelPreference(val label: String) {
    QUICK("Quick chat / less loading"), CONTEXT("Longer context"), SMALL("Smaller RAM footprint")
}
internal enum class ModelTask(val label: String) {
    GENERAL("General chat"), CODING("Coding"), REASONING("Reasoning"), MATH("Maths"),
    DOCUMENT_TEXT("Document text"), TOOL_PLANNING("Tool planning");

    companion object {
        fun tags(values: Set<*>): Set<ModelTask> = entries.filter { it != GENERAL && it.name in values }.toSet()
    }
}
internal data class ModelCandidate(val name: String, val bytes: Long, val estimatedContext: Int?, val resident: Boolean,
                                   val tasks: Set<ModelTask> = emptySet())
internal data class ModelAdvice(val candidate: ModelCandidate, val reason: String)

/** Advisory only. Never changes provider, profile, context, or resident model. */
internal object ModelAdvisor {
    fun recommend(candidates: List<ModelCandidate>, preference: ModelPreference): ModelAdvice? {
        val usable = candidates.filter { it.bytes > 0 && (it.resident || (it.estimatedContext ?: 0) >= 256) }
        val chosen = when (preference) {
            ModelPreference.QUICK -> usable.sortedWith(compareByDescending<ModelCandidate> { it.resident }
                .thenBy { it.bytes }.thenByDescending { it.estimatedContext ?: 0 }).firstOrNull()
            ModelPreference.CONTEXT -> usable.filter { (it.estimatedContext ?: 0) >= 256 }
                .sortedWith(compareByDescending<ModelCandidate> { it.estimatedContext ?: 0 }
                    .thenByDescending { it.resident }.thenBy { it.bytes }).firstOrNull()
            ModelPreference.SMALL -> usable.sortedWith(compareBy<ModelCandidate> { it.bytes }
                .thenByDescending { it.resident }.thenByDescending { it.estimatedContext ?: 0 }).firstOrNull()
        } ?: return null
        val reason = when (preference) {
            ModelPreference.QUICK -> if (chosen.resident) "Already resident; no model reload is needed." else "Smallest eligible file by size; speed is not guaranteed."
            ModelPreference.CONTEXT -> "Highest conservative estimated context under the selected memory profile."
            ModelPreference.SMALL -> "Smallest eligible model file; actual RAM also depends on context and architecture."
        }
        return ModelAdvice(chosen, reason)
    }
}
