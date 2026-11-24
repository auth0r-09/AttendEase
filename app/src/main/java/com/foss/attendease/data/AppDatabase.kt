package com.foss.attendease.data
import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.*

@Database(entities = [Subject::class, TimetableSlot::class, AttendanceLog::class, ExamScore::class, ChecklistItem::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun academicDao(): AcademicDao
    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subjects ADD COLUMN semester INTEGER NOT NULL DEFAULT 5")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_timetable_slots_dayOfWeek ON timetable_slots(dayOfWeek)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_attendance_logs_subjectId_dateEpochDay ON attendance_logs(subjectId, dateEpochDay)")
            }
        }

        @Volatile private var INSTANCE: AppDatabase? = null
        fun getDatabase(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "attendease_academic.db")
                .fallbackToDestructiveMigration(true)
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
            .build().also { INSTANCE = it }
        }
    }
}
