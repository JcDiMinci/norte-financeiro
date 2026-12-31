# Regras R8 / ProGuard do Norte Financeiro (com.financasquinzenal.app)
# Referenciado por app/build.gradle.kts em buildTypes.release.

# Preserva nomes de arquivo e números de linha em stack traces de crash
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Entry points Android instanciados por reflexão (WorkManager / Receivers / Widget)
-keep class com.financasquinzenal.app.ReminderWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.financasquinzenal.app.ReminderReceiver {
    public <init>();
}
-keep class com.financasquinzenal.app.FinanceWidgetProvider {
    public <init>();
}

# Preserva nomes e membros de Enums persistidos/resolvidos em runtime (ex.: AppThemeMode)
-keepnames enum com.financasquinzenal.app.** { *; }
-keepclassmembers enum com.financasquinzenal.app.ui.theme.AppThemeMode { *; }
-keepclassmembers enum com.financasquinzenal.app.domain.model.** { *; }

# ViewModel instanciado por reflexão pelo AndroidViewModelFactory
-keep class com.financasquinzenal.app.ui.home.MainAppViewModel {
    public <init>(android.app.Application);
}

# Preserva construtores de RoomDatabase / WorkManager / App Startup usados por reflexão no R8 full mode
-keep class * extends androidx.room.RoomDatabase {
    public <init>();
}
-keep class androidx.work.impl.WorkDatabase_Impl {
    *;
}
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.startup.Initializer {
    public <init>();
}
