package com.foss.attendease.utils

import com.foss.attendease.data.*
import org.json.JSONArray
import org.json.JSONObject

object BackupManager {
    fun exportToJson(
        subjects: List<Subject>,
        slots: List<TimetableSlot>,
        logs: List<AttendanceLog>,
        scores: List<ExamScore>
    ): String {
        val root = JSONObject().apply {
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
        }
        root.put("subjects", JSONArray().apply {
            subjects.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("code", s.code)
                    put("type", s.type.name)
                    put("targetPercentage", s.targetPercentage)
                    put("credits", s.credits)
                    put("semester", s.semester)
                })
            }
        })
        root.put("timetableSlots", JSONArray().apply {
            slots.forEach { sl ->
                put(JSONObject().apply {
                    put("subjectId", sl.subjectId)
                    put("dayOfWeek", sl.dayOfWeek)
                    put("startTime", sl.startTime)
                    put("endTime", sl.endTime)
                    put("roomOrLab", sl.roomOrLab)
                    put("weight", sl.weight)
                })
            }
        })
        root.put("attendanceLogs", JSONArray().apply {
            logs.forEach { lg ->
                put(JSONObject().apply {
                    put("subjectId", lg.subjectId)
                    put("dateEpochDay", lg.dateEpochDay)
                    put("timeSlot", lg.timeSlot)
                    put("status", lg.status.name)
                    put("weight", lg.weight)
                    put("note", lg.note)
                })
            }
        })
        root.put("examScores", JSONArray().apply {
            scores.forEach { sc ->
                put(JSONObject().apply {
                    put("subjectId", sc.subjectId)
                    put("examName", sc.examName)
                    put("marksObtained", sc.marksObtained.toDouble())
                    put("maxMarks", sc.maxMarks.toDouble())
                })
            }
        })
        return root.toString(2)
    }

    suspend fun importFromJson(jsonString: String, dao: AcademicDao) {
        val root = JSONObject(jsonString)
        dao.clearAllData()
        val idMap = mutableMapOf<Int, Int>()
        val subjArr = root.getJSONArray("subjects")
        for (i in 0 until subjArr.length()) {
            val obj = subjArr.getJSONObject(i)
            val subType = runCatching { SubjectType.valueOf(obj.optString("type", "THEORY")) }
                .getOrDefault(SubjectType.THEORY)
            idMap[obj.getInt("id")] = dao.insertSubject(
                Subject(
                    name = obj.getString("name"),
                    code = obj.optString("code", ""),
                    type = subType,
                    targetPercentage = obj.optInt("targetPercentage", 75),
                    credits = obj.optInt("credits", 3),
                    semester = obj.optInt("semester", 5)
                )
            ).toInt()
        }
        val slotArr = root.optJSONArray("timetableSlots") ?: JSONArray()
        for (i in 0 until slotArr.length()) {
            val obj = slotArr.getJSONObject(i)
            val mappedId = idMap[obj.getInt("subjectId")] ?: continue
            dao.insertSlot(
                TimetableSlot(
                    subjectId = mappedId,
                    dayOfWeek = obj.getInt("dayOfWeek"),
                    startTime = obj.getString("startTime"),
                    endTime = obj.getString("endTime"),
                    roomOrLab = obj.optString("roomOrLab", ""),
                    weight = obj.optInt("weight", 1)
                )
            )
        }
        val logArr = root.optJSONArray("attendanceLogs") ?: JSONArray()
        for (i in 0 until logArr.length()) {
            val obj = logArr.getJSONObject(i)
            val mappedId = idMap[obj.getInt("subjectId")] ?: continue
            val st = runCatching { AttendanceStatus.valueOf(obj.optString("status", "PRESENT")) }
                .getOrDefault(AttendanceStatus.PRESENT)
            dao.insertLog(
                AttendanceLog(
                    subjectId = mappedId,
                    dateEpochDay = obj.getLong("dateEpochDay"),
                    timeSlot = obj.optString("timeSlot", ""),
                    status = st,
                    weight = obj.optInt("weight", 1),
                    note = obj.optString("note", "")
                )
            )
        }
        val scoreArr = root.optJSONArray("examScores") ?: JSONArray()
        for (i in 0 until scoreArr.length()) {
            val obj = scoreArr.getJSONObject(i)
            val mappedId = idMap[obj.getInt("subjectId")] ?: continue
            dao.insertScore(
                ExamScore(
                    subjectId = mappedId,
                    examName = obj.getString("examName"),
                    marksObtained = obj.getDouble("marksObtained").toFloat(),
                    maxMarks = obj.getDouble("maxMarks").toFloat()
                )
            )
        }
    }
}
