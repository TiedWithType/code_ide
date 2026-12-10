.class public Lcom/aor/droidedit/util/ColorPickerDialog;
.super Landroid/app/Dialog;
.source "ColorPickerDialog.java"

# Okno wyboru koloru: WebView z assets/colorpicker/index.html (sRGB / OKLCH).
# Wynik wraca nawigacją codeide-color:ok:AARRGGBB albo codeide-color:cancel.

.annotation system Ldalvik/annotation/MemberClasses;
    value = {
        Lcom/aor/droidedit/util/ColorPickerDialog$Client;,
        Lcom/aor/droidedit/util/ColorPickerDialog$ColorSelectedListener;
    }
.end annotation

.field private mBackdrop:I
.field private mColor:I
.field private mHasBackdrop:Z
.field private mLabel:Ljava/lang/String;
.field private mListener:Lcom/aor/droidedit/util/ColorPickerDialog$ColorSelectedListener;
.field private mShowOld:Z

.method public constructor <init>(Landroid/content/Context;)V
    .locals 1
    invoke-direct {p0, p1}, Landroid/app/Dialog;-><init>(Landroid/content/Context;)V
    const/4 v0, -0x1
    iput v0, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mColor:I
    const/4 v0, 0x1
    iput-boolean v0, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mShowOld:Z
    invoke-virtual {p0, v0}, Lcom/aor/droidedit/util/ColorPickerDialog;->requestWindowFeature(I)Z
    return-void
.end method

.method public setColor(I)V
    .locals 0
    iput p1, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mColor:I
    return-void
.end method

.method public setOnColorListener(Lcom/aor/droidedit/util/ColorPickerDialog$ColorSelectedListener;)V
    .locals 0
    iput-object p1, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mListener:Lcom/aor/droidedit/util/ColorPickerDialog$ColorSelectedListener;
    return-void
.end method

.method public setShowOldColor(Z)V
    .locals 0
    iput-boolean p1, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mShowOld:Z
    return-void
.end method

.method public setBackdrop(I)V
    .locals 1
    iput p1, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mBackdrop:I
    const/4 v0, 0x1
    iput-boolean v0, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mHasBackdrop:Z
    return-void
.end method

.method public setLabel(Ljava/lang/String;)V
    .locals 0
    iput-object p1, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mLabel:Ljava/lang/String;
    return-void
.end method

.method public handleUrl(Ljava/lang/String;)Z
    .locals 3

    const-string v0, "codeide-color:ok:"
    invoke-virtual {p1, v0}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
    move-result v1
    if-eqz v1, :close

    :try_start_0
    invoke-virtual {v0}, Ljava/lang/String;->length()I
    move-result v1
    invoke-virtual {p1, v1}, Ljava/lang/String;->substring(I)Ljava/lang/String;
    move-result-object v0
    const/16 v1, 0x10
    invoke-static {v0, v1}, Ljava/lang/Long;->parseLong(Ljava/lang/String;I)J
    move-result-wide v0
    long-to-int v0, v0
    iget-object v1, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mListener:Lcom/aor/droidedit/util/ColorPickerDialog$ColorSelectedListener;
    if-eqz v1, :close
    invoke-interface {v1, v0}, Lcom/aor/droidedit/util/ColorPickerDialog$ColorSelectedListener;->colorSelected(I)V
    :try_end_0
    .catch Ljava/lang/NumberFormatException; {:try_start_0 .. :try_end_0} :close

    :close
    # anulowanie, wynik albo każda inna nawigacja zamyka okno; WebView nie opuszcza assets
    invoke-virtual {p0}, Lcom/aor/droidedit/util/ColorPickerDialog;->dismiss()V
    const/4 v0, 0x1
    return v0
.end method

.method public show()V
    .locals 6

    new-instance v0, Landroid/webkit/WebView;
    invoke-virtual {p0}, Lcom/aor/droidedit/util/ColorPickerDialog;->getContext()Landroid/content/Context;
    move-result-object v1
    invoke-direct {v0, v1}, Landroid/webkit/WebView;-><init>(Landroid/content/Context;)V

    invoke-virtual {v0}, Landroid/webkit/WebView;->getSettings()Landroid/webkit/WebSettings;
    move-result-object v1
    const/4 v2, 0x1
    invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setJavaScriptEnabled(Z)V
    invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setDomStorageEnabled(Z)V
    const/4 v2, 0x0
    invoke-virtual {v0, v2}, Landroid/webkit/WebView;->setBackgroundColor(I)V

    new-instance v1, Lcom/aor/droidedit/util/ColorPickerDialog$Client;
    invoke-direct {v1, p0}, Lcom/aor/droidedit/util/ColorPickerDialog$Client;-><init>(Lcom/aor/droidedit/util/ColorPickerDialog;)V
    invoke-virtual {v0, v1}, Landroid/webkit/WebView;->setWebViewClient(Landroid/webkit/WebViewClient;)V
    invoke-virtual {p0, v0}, Lcom/aor/droidedit/util/ColorPickerDialog;->setContentView(Landroid/view/View;)V

    new-instance v1, Ljava/lang/StringBuilder;
    const-string v2, "file:///android_asset/colorpicker/index.html#c="
    invoke-direct {v1, v2}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget v2, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mColor:I
    invoke-static {v2}, Ljava/lang/Integer;->toHexString(I)Ljava/lang/String;
    move-result-object v2
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    iget-boolean v2, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mHasBackdrop:Z
    if-eqz v2, :no_bg
    const-string v2, "&bg="
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v2, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mBackdrop:I
    invoke-static {v2}, Ljava/lang/Integer;->toHexString(I)Ljava/lang/String;
    move-result-object v2
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    :no_bg

    iget-object v2, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mLabel:Ljava/lang/String;
    if-eqz v2, :no_label
    const-string v3, "&label="
    invoke-virtual {v1, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-static {v2}, Landroid/net/Uri;->encode(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v2
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    :no_label

    iget-boolean v2, p0, Lcom/aor/droidedit/util/ColorPickerDialog;->mShowOld:Z
    if-nez v2, :old
    const-string v2, "&old=0"
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    :old

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {v0, v1}, Landroid/webkit/WebView;->loadUrl(Ljava/lang/String;)V

    invoke-super {p0}, Landroid/app/Dialog;->show()V

    # przezroczyste tło okna (kartę rysuje strona), szerokość ekranu,
    # wysokość min(92% ekranu, 640dp)
    invoke-virtual {p0}, Lcom/aor/droidedit/util/ColorPickerDialog;->getWindow()Landroid/view/Window;
    move-result-object v0
    if-eqz v0, :done
    new-instance v1, Landroid/graphics/drawable/ColorDrawable;
    const/4 v2, 0x0
    invoke-direct {v1, v2}, Landroid/graphics/drawable/ColorDrawable;-><init>(I)V
    invoke-virtual {v0, v1}, Landroid/view/Window;->setBackgroundDrawable(Landroid/graphics/drawable/Drawable;)V

    invoke-virtual {p0}, Lcom/aor/droidedit/util/ColorPickerDialog;->getContext()Landroid/content/Context;
    move-result-object v1
    invoke-virtual {v1}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
    move-result-object v1
    invoke-virtual {v1}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;
    move-result-object v1
    iget v2, v1, Landroid/util/DisplayMetrics;->heightPixels:I
    int-to-float v2, v2
    const v3, 0x3f6b851f    # 0.92f
    mul-float/2addr v2, v3
    iget v3, v1, Landroid/util/DisplayMetrics;->density:F
    const/high16 v4, 0x44200000    # 640.0f
    mul-float/2addr v3, v4
    invoke-static {v2, v3}, Ljava/lang/Math;->min(FF)F
    move-result v2
    float-to-int v2, v2
    const/4 v3, -0x1
    invoke-virtual {v0, v3, v2}, Landroid/view/Window;->setLayout(II)V

    :done
    return-void
.end method
