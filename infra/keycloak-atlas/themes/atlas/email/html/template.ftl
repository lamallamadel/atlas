<#-- Mise en page commune des e-mails. Styles en ligne : beaucoup de messageries ignorent le reste. -->
<#macro emailLayout>
<!DOCTYPE html>
<html lang="${msg("atlasLang")}" dir="${msg("atlasDir")}">
<head><meta charset="utf-8"></head>
<body style="margin:0;padding:24px 12px;background:#f8f7f4;color:#18160f;font-family:'Segoe UI',system-ui,-apple-system,Arial,sans-serif;font-size:15px;line-height:1.55">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0"><tr><td align="center">
<table role="presentation" width="560" cellpadding="0" cellspacing="0" style="max-width:560px;width:100%;background:#ffffff;border:1px solid #d4d0c8;border-radius:14px">
<tr><td style="padding:20px 28px;border-bottom:1px solid #e0ddd6;color:#0d2c4a;font-size:18px;font-weight:700">Atlas Immobilier</td></tr>
<tr><td style="padding:20px 28px">
    <#nested>
</td></tr>
<tr><td style="padding:14px 28px;border-top:1px solid #e0ddd6;color:#605c52;font-size:13px">${msg("atlasEmailFooter")}</td></tr>
</table>
</td></tr></table>
</body>
</html>
</#macro>
