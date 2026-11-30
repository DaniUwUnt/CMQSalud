package cl.duoc.cmqsalud.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import cl.duoc.cmqsalud.model.Documento
import cl.duoc.cmqsalud.model.CambioDocumento
import cl.duoc.cmqsalud.model.EventoAuditoriaDocumento
import cl.duoc.cmqsalud.model.MensajeEquipo

@Database(
    entities = [Documento::class, EventoAuditoriaDocumento::class, CambioDocumento::class, MensajeEquipo::class],
    version = 12,
    exportSchema = false
)
@TypeConverters(ConversorAdjuntos::class)
abstract class CMQDatabase : RoomDatabase() {
    abstract fun documentoDao(): DocumentoDao
    abstract fun equipoDao(): EquipoDao

    companion object {
        @Volatile private var INSTANCE: CMQDatabase? = null

        /** Conserva documentos existentes: nunca usar destructiveMigration. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN deletedAt INTEGER")
                db.execSQL("""CREATE TABLE IF NOT EXISTS `auditoria_documentos` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `documentoId` INTEGER NOT NULL,
                    `documentoNombre` TEXT NOT NULL,
                    `actorCorreo` TEXT NOT NULL,
                    `actorNombre` TEXT NOT NULL,
                    `accion` TEXT NOT NULL,
                    `descripcion` TEXT NOT NULL,
                    `fecha` INTEGER NOT NULL
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_auditoria_documentos_documentoId` ON `auditoria_documentos` (`documentoId`)")
            }
        }

        /** La descripción es opcional. Migración no destructiva; los anteriores quedan con texto vacío. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN descripcion TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Flujo de revisión demostrativo: conserva documentos de versiones previas. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN observacionRevision TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE documentos ADD COLUMN revisadoPor TEXT")
                db.execSQL("ALTER TABLE documentos ADD COLUMN fechaRevision INTEGER")
            }
        }

        /** Agrega la última modificación sin borrar documentos existentes; inicializa con su fecha de creación. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN fechaModificacion INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""UPDATE documentos
                    SET fechaModificacion = MAX(fechaCarga, COALESCE(
                        (SELECT MAX(fecha) FROM auditoria_documentos
                         WHERE auditoria_documentos.documentoId = documentos.id
                           AND auditoria_documentos.accion IN ('EDICIÓN', 'REVISIÓN')),
                        fechaCarga
                    ))""")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN titularId TEXT")
                db.execSQL("ALTER TABLE documentos ADD COLUMN creadoPorId TEXT")
                db.execSQL("""CREATE TABLE IF NOT EXISTS cambios_documento (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    documentoId INTEGER NOT NULL,
                    titularPropuestoId TEXT,
                    titularPropuestoNombre TEXT NOT NULL,
                    solicitanteId TEXT NOT NULL,
                    solicitanteNombre TEXT NOT NULL,
                    solicitanteCorreo TEXT NOT NULL,
                    fechaSolicitud INTEGER NOT NULL,
                    anterior_nombre TEXT NOT NULL,
                    anterior_descripcion TEXT NOT NULL,
                    anterior_adjuntoUri TEXT,
                    anterior_adjuntoNombre TEXT,
                    propuesta_nombre TEXT NOT NULL,
                    propuesta_descripcion TEXT NOT NULL,
                    propuesta_adjuntoUri TEXT,
                    propuesta_adjuntoNombre TEXT,
                    campos TEXT NOT NULL,
                    estado TEXT NOT NULL,
                    revisorNombre TEXT,
                    revisorCorreo TEXT,
                    fechaRevision INTEGER,
                    motivo TEXT NOT NULL,
                    reenvioDe INTEGER
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cambios_documento_documentoId ON cambios_documento (documentoId)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS mensajes_equipo (
                        id TEXT NOT NULL PRIMARY KEY,
                        autorId TEXT NOT NULL,
                        autor TEXT NOT NULL,
                        texto TEXT NOT NULL,
                        fecha INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN adjuntos TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE cambios_documento ADD COLUMN anterior_adjuntos TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE cambios_documento ADD COLUMN propuesta_adjuntos TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE mensajes_equipo ADD COLUMN rolAutor TEXT")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mensajes_equipo ADD COLUMN respuesta_id TEXT")
                db.execSQL("ALTER TABLE mensajes_equipo ADD COLUMN respuesta_autorId TEXT")
                db.execSQL("ALTER TABLE mensajes_equipo ADD COLUMN respuesta_autor TEXT")
                db.execSQL("ALTER TABLE mensajes_equipo ADD COLUMN respuesta_texto TEXT")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE auditoria_documentos ADD COLUMN motivoRetiro TEXT")
                db.execSQL("ALTER TABLE auditoria_documentos ADD COLUMN tipoDocumento TEXT")
                db.execSQL("ALTER TABLE auditoria_documentos ADD COLUMN titularId TEXT")
                db.execSQL("ALTER TABLE auditoria_documentos ADD COLUMN creadoPorId TEXT")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN fechaLimite INTEGER")
                db.execSQL("ALTER TABLE documentos ADD COLUMN contratoId INTEGER")
                db.execSQL("ALTER TABLE documentos ADD COLUMN operacionRegistro TEXT")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_documentos_creadoPorId_operacionRegistro ON documentos (creadoPorId, operacionRegistro)")
                for (prefijo in listOf("anterior", "propuesta")) {
                    db.execSQL("ALTER TABLE cambios_documento ADD COLUMN ${prefijo}_fechaLimite INTEGER")
                    db.execSQL("ALTER TABLE cambios_documento ADD COLUMN ${prefijo}_contratoId INTEGER")
                }
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documentos ADD COLUMN antecedenteSensible INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE auditoria_documentos ADD COLUMN antecedenteSensible INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal fun abrir(context: Context, nombre: String): CMQDatabase =
            Room.databaseBuilder(
                context.applicationContext, CMQDatabase::class.java, nombre
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12)
                .build()

        fun getInstance(context: Context): CMQDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: abrir(context, "cmq_salud.db").also { INSTANCE = it }
        }
    }
}
