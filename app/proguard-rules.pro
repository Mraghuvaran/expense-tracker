# Narrowed release rules (was: -keep everything under com.minimalist.expenses.**).
# Libraries (Room, WorkManager, DataStore, Compose) ship their own consumer
# rules via their AARs; only app-side reflection/JNI boundaries need keeps.

# --- Room: database, DAO, entities + @Query result POJOs ---
# Referenced by generated *_Impl code and runtime schema validation.
-keep class com.minimalist.expenses.data.AppDatabase { *; }
-keep class com.minimalist.expenses.data.ExpenseDao { *; }
-keep class com.minimalist.expenses.data.Transaction { *; }
-keep class com.minimalist.expenses.data.Budget { *; }
-keep class com.minimalist.expenses.data.SplitBill { *; }
-keep class com.minimalist.expenses.data.SplitShare { *; }
-keep class com.minimalist.expenses.data.ClassificationFeedback { *; }
-keep class com.minimalist.expenses.data.CategoryTotal { *; }
-keep class com.minimalist.expenses.data.SmsKeyRow { *; }
-keep class com.minimalist.expenses.data.BillWithShares { *; }

# --- ONNX Runtime Android (THX-01 v2 decision model JNI/native classes) ---
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# --- JNI bridge: native method names/signatures must survive for dlsym ---
# (libexpensellama.so calls Java_com_minimalist_expenses_ai_LlamaBridge_*).
-keepclasseswithmembernames class com.minimalist.expenses.ai.LlamaBridge {
    native <methods>;
}
-keep class com.minimalist.expenses.ai.LlamaBridge { *; }

# --- WorkManager: instantiated reflectively via (Context, WorkerParameters) ---
-keep class com.minimalist.expenses.ai.AiParseWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# --- DataStore: Preferences (not Proto) + org.json: no reflection, no rules needed ---
