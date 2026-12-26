package com.mattaatta.repository

import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class AcademicCatalogSnapshot(
    val institutions: List<String>,
    val disciplines: List<String>,
    val institutionCourses: Map<String, List<String>>,
    val institutionCourseDisciplines: Map<String, List<String>>,
    val disciplineSchedules: Map<String, String>
)

/**
 * Persiste o catálogo académico (instituições, cursos, disciplinas e agendamentos)
 * em SharedPreferences via Gson. Extraído do MainViewModel para melhor organização.
 */
class AcademicCatalogStore(
    private val prefs: SharedPreferences,
    private val gson: Gson = Gson()
) {
    fun save(snapshot: AcademicCatalogSnapshot) {
        prefs.edit()
            .putString(KEY_INSTITUTIONS, gson.toJson(snapshot.institutions))
            .putString(KEY_DISCIPLINES, gson.toJson(snapshot.disciplines))
            .putString(KEY_COURSES_MAP, gson.toJson(snapshot.institutionCourses))
            .putString(KEY_COURSE_DISCS_MAP, gson.toJson(snapshot.institutionCourseDisciplines))
            .putString(KEY_SCHEDULES_MAP, gson.toJson(snapshot.disciplineSchedules))
            .apply()
    }

    fun load(defaults: AcademicCatalogSnapshot): AcademicCatalogSnapshot {
        return try {
            val listType = object : TypeToken<List<String>>() {}.type
            val mapListType = object : TypeToken<Map<String, List<String>>>() {}.type
            val mapStringType = object : TypeToken<Map<String, String>>() {}.type

            val insts = prefs.getString(KEY_INSTITUTIONS, null)
                ?.let { gson.fromJson<List<String>>(it, listType) }
                ?: defaults.institutions
            val discs = prefs.getString(KEY_DISCIPLINES, null)
                ?.let { gson.fromJson<List<String>>(it, listType) }
                ?: defaults.disciplines
            val courses = prefs.getString(KEY_COURSES_MAP, null)
                ?.let { gson.fromJson<Map<String, List<String>>>(it, mapListType) }
                ?: defaults.institutionCourses
            val courseDiscs = prefs.getString(KEY_COURSE_DISCS_MAP, null)
                ?.let { gson.fromJson<Map<String, List<String>>>(it, mapListType) }
                ?: defaults.institutionCourseDisciplines
            val schedules = prefs.getString(KEY_SCHEDULES_MAP, null)
                ?.let { gson.fromJson<Map<String, String>>(it, mapStringType) }
                ?: defaults.disciplineSchedules

            AcademicCatalogSnapshot(
                institutions = insts,
                disciplines = discs,
                institutionCourses = courses,
                institutionCourseDisciplines = courseDiscs,
                disciplineSchedules = schedules
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load academic catalog from prefs; keeping defaults", e)
            defaults
        }
    }

    companion object {
        private const val TAG = "AcademicCatalogStore"
        private const val KEY_INSTITUTIONS = "academic_institutions_json"
        private const val KEY_DISCIPLINES = "academic_disciplines_json"
        private const val KEY_COURSES_MAP = "academic_courses_map_json"
        private const val KEY_COURSE_DISCS_MAP = "academic_course_discs_map_json"
        private const val KEY_SCHEDULES_MAP = "academic_schedules_map_json"
    }
}
