.method private static legacyKey(I)Ljava/lang/String;
    .locals 1
    .param p0, "token"    # I

    packed-switch p0, :pswitch_data_lk
    const-string v0, "normal"
    return-object v0

    :lk_comment
    const-string v0, "comment"
    return-object v0
    :lk_type
    const-string v0, "type"
    return-object v0
    :lk_function
    const-string v0, "function"
    return-object v0
    :lk_error
    const-string v0, "error"
    return-object v0
    :lk_reserved
    const-string v0, "reserved"
    return-object v0
    :lk_identifier
    const-string v0, "identifier"
    return-object v0
    :lk_literal
    const-string v0, "literal"
    return-object v0
    :lk_preprocessor
    const-string v0, "preprocessor"
    return-object v0
    :lk_operator
    const-string v0, "operator"
    return-object v0

    :pswitch_data_lk
    .packed-switch 0x1
        :lk_comment
        :lk_comment
        :lk_comment
        :lk_comment
        :lk_type
        :lk_function
        :lk_error
        :lk_reserved
        :lk_reserved
        :lk_reserved
        :lk_reserved
        :lk_identifier
        :lk_literal
        :lk_literal
        :lk_literal
        :lk_literal
        :lk_preprocessor
        :lk_operator
    .end packed-switch
.end method

.method public static tokenKey(I)Ljava/lang/String;
    .locals 2
    .param p0, "token"    # I

    sget-object v0, Lcom/aor/droidedit/highlighting/syntax/Token;->TOKEN_TYPES:[Ljava/lang/String;
    aget-object v0, v0, p0
    sget-object v1, Ljava/util/Locale;->ROOT:Ljava/util/Locale;
    invoke-virtual {v0, v1}, Ljava/lang/String;->toLowerCase(Ljava/util/Locale;)Ljava/lang/String;
    move-result-object v0
    return-object v0
.end method

.method private static prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    .locals 2
    .param p0, "id"    # Ljava/lang/String;
    .param p1, "name"    # Ljava/lang/String;

    new-instance v0, Ljava/lang/StringBuilder;
    const-string v1, "theme."
    invoke-direct {v0, v1}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual {v0, p0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v1, "."
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v0
    return-object v0
.end method

.method private static loadTokenStyles(Ljava/util/Properties;ILcom/aor/droidedit/theme/Theme;)V
    .locals 5
    .param p0, "properties"    # Ljava/util/Properties;
    .param p1, "themeid"    # I
    .param p2, "theme"    # Lcom/aor/droidedit/theme/Theme;

    invoke-static {p1}, Ljava/lang/Integer;->toString(I)Ljava/lang/String;
    move-result-object v0
    const/4 v1, 0x1

    :loop
    const/16 v2, 0x13
    if-ge v1, v2, :done

    invoke-static {v1}, Lcom/aor/droidedit/theme/Theme;->tokenKey(I)Ljava/lang/String;
    move-result-object v2
    invoke-static {v0, v2}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v2
    invoke-virtual {p0, v2}, Ljava/util/Properties;->getProperty(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v3
    if-nez v3, :have
    invoke-static {v1}, Lcom/aor/droidedit/theme/Theme;->legacyKey(I)Ljava/lang/String;
    move-result-object v2
    invoke-static {v0, v2}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v2
    invoke-virtual {p0, v2}, Ljava/util/Properties;->getProperty(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v3

    :have
    invoke-virtual {v3}, Ljava/lang/String;->trim()Ljava/lang/String;
    move-result-object v3
    invoke-static {v3}, Landroid/graphics/Color;->parseColor(Ljava/lang/String;)I
    move-result v3
    new-instance v4, Lcom/aor/droidedit/theme/Style;
    invoke-direct {v4, v3}, Lcom/aor/droidedit/theme/Style;-><init>(I)V
    invoke-direct {p2, v4}, Lcom/aor/droidedit/theme/Theme;->addStyle(Lcom/aor/droidedit/theme/Style;)V

    add-int/lit8 v1, v1, 0x1
    goto :loop

    :done
    return-void
.end method

.method private static loadCustomTokenStyles(Landroid/content/SharedPreferences;Ljava/lang/String;Lcom/aor/droidedit/theme/Theme;)V
    .locals 5
    .param p0, "prefs"    # Landroid/content/SharedPreferences;
    .param p1, "id"    # Ljava/lang/String;
    .param p2, "theme"    # Lcom/aor/droidedit/theme/Theme;

    const/4 v1, 0x1

    :loop
    const/16 v2, 0x13
    if-ge v1, v2, :done

    invoke-static {v1}, Lcom/aor/droidedit/theme/Theme;->tokenKey(I)Ljava/lang/String;
    move-result-object v2
    invoke-static {p1, v2}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v2
    const/4 v0, 0x0
    invoke-interface {p0, v2, v0}, Landroid/content/SharedPreferences;->getString(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v3
    if-nez v3, :have
    invoke-static {v1}, Lcom/aor/droidedit/theme/Theme;->legacyKey(I)Ljava/lang/String;
    move-result-object v2
    invoke-static {p1, v2}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v2
    const-string v0, "#FFFFFFFF"
    invoke-interface {p0, v2, v0}, Landroid/content/SharedPreferences;->getString(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v3

    :have
    invoke-virtual {v3}, Ljava/lang/String;->trim()Ljava/lang/String;
    move-result-object v3
    invoke-static {v3}, Landroid/graphics/Color;->parseColor(Ljava/lang/String;)I
    move-result v3
    new-instance v4, Lcom/aor/droidedit/theme/Style;
    invoke-direct {v4, v3}, Lcom/aor/droidedit/theme/Style;-><init>(I)V
    invoke-direct {p2, v4}, Lcom/aor/droidedit/theme/Theme;->addStyle(Lcom/aor/droidedit/theme/Style;)V

    add-int/lit8 v1, v1, 0x1
    goto :loop

    :done
    return-void
.end method

.method public static saveTo(Lcom/aor/droidedit/theme/Theme;Landroid/content/SharedPreferences$Editor;Ljava/lang/String;)V
    .locals 4
    .param p0, "theme"    # Lcom/aor/droidedit/theme/Theme;
    .param p1, "editor"    # Landroid/content/SharedPreferences$Editor;
    .param p2, "id"    # Ljava/lang/String;

    const-string v0, "background"
    invoke-static {p2, v0}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    invoke-virtual {p0}, Lcom/aor/droidedit/theme/Theme;->getBackgroundHex()Ljava/lang/String;
    move-result-object v1
    invoke-interface {p1, v0, v1}, Landroid/content/SharedPreferences$Editor;->putString(Ljava/lang/String;Ljava/lang/String;)Landroid/content/SharedPreferences$Editor;

    const-string v0, "normal"
    invoke-static {p2, v0}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {p0, v1}, Lcom/aor/droidedit/theme/Theme;->getColorHex(I)Ljava/lang/String;
    move-result-object v1
    invoke-interface {p1, v0, v1}, Landroid/content/SharedPreferences$Editor;->putString(Ljava/lang/String;Ljava/lang/String;)Landroid/content/SharedPreferences$Editor;

    # od OPERATOR do COMMENT1: klucz bazowy grupy dostaje kolor pierwszego tokenu grupy
    const/16 v2, 0x12

    :loop
    if-lez v2, :done
    invoke-virtual {p0, v2}, Lcom/aor/droidedit/theme/Theme;->getColorHex(I)Ljava/lang/String;
    move-result-object v1
    invoke-static {v2}, Lcom/aor/droidedit/theme/Theme;->tokenKey(I)Ljava/lang/String;
    move-result-object v0
    invoke-static {p2, v0}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    invoke-interface {p1, v0, v1}, Landroid/content/SharedPreferences$Editor;->putString(Ljava/lang/String;Ljava/lang/String;)Landroid/content/SharedPreferences$Editor;
    invoke-static {v2}, Lcom/aor/droidedit/theme/Theme;->legacyKey(I)Ljava/lang/String;
    move-result-object v0
    invoke-static {p2, v0}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    invoke-interface {p1, v0, v1}, Landroid/content/SharedPreferences$Editor;->putString(Ljava/lang/String;Ljava/lang/String;)Landroid/content/SharedPreferences$Editor;
    add-int/lit8 v2, v2, -0x1
    goto :loop

    :done
    return-void
.end method

.method public static removeTokenKeys(Landroid/content/SharedPreferences$Editor;Ljava/lang/String;)V
    .locals 2
    .param p0, "editor"    # Landroid/content/SharedPreferences$Editor;
    .param p1, "id"    # Ljava/lang/String;

    const/4 v1, 0x1

    :loop
    const/16 v0, 0x13
    if-ge v1, v0, :done
    invoke-static {v1}, Lcom/aor/droidedit/theme/Theme;->tokenKey(I)Ljava/lang/String;
    move-result-object v0
    invoke-static {p1, v0}, Lcom/aor/droidedit/theme/Theme;->prefKey(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    invoke-interface {p0, v0}, Landroid/content/SharedPreferences$Editor;->remove(Ljava/lang/String;)Landroid/content/SharedPreferences$Editor;
    add-int/lit8 v1, v1, 0x1
    goto :loop

    :done
    return-void
.end method
