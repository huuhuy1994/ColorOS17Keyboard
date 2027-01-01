-keep public class com.example.coloros17ime.ColorOS17IME
-keep public class com.example.coloros17ime.ui.settings.SettingsActivity
-keep public class com.example.coloros17ime.ui.keyboard.LiquidGlassKeyboardView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keepclasseswithmembers class * extends android.view.View {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keep public class com.example.coloros17ime.ui.keyboard.GlassPanelContainer {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
# LiquidShape được gọi theo tên từ XML trong res/drawable nên R8 không tự thấy.
-keep class com.example.coloros17ime.ui.theme.LiquidShape { <init>(); }
