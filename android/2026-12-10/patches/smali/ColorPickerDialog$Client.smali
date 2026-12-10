.class Lcom/aor/droidedit/util/ColorPickerDialog$Client;
.super Landroid/webkit/WebViewClient;
.source "ColorPickerDialog.java"

.annotation system Ldalvik/annotation/EnclosingClass;
    value = Lcom/aor/droidedit/util/ColorPickerDialog;
.end annotation

.annotation system Ldalvik/annotation/InnerClass;
    accessFlags = 0x8
    name = "Client"
.end annotation

.field final dialog:Lcom/aor/droidedit/util/ColorPickerDialog;

.method constructor <init>(Lcom/aor/droidedit/util/ColorPickerDialog;)V
    .locals 0
    invoke-direct {p0}, Landroid/webkit/WebViewClient;-><init>()V
    iput-object p1, p0, Lcom/aor/droidedit/util/ColorPickerDialog$Client;->dialog:Lcom/aor/droidedit/util/ColorPickerDialog;
    return-void
.end method

# Domyślna wersja z WebResourceRequest (API 24+) deleguje do tej metody.
.method public shouldOverrideUrlLoading(Landroid/webkit/WebView;Ljava/lang/String;)Z
    .locals 1
    iget-object v0, p0, Lcom/aor/droidedit/util/ColorPickerDialog$Client;->dialog:Lcom/aor/droidedit/util/ColorPickerDialog;
    invoke-virtual {v0, p2}, Lcom/aor/droidedit/util/ColorPickerDialog;->handleUrl(Ljava/lang/String;)Z
    move-result v0
    return v0
.end method
