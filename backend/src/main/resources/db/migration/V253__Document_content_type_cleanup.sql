-- SF-27 lot 0 : la vérification simulée écrivait « | AI_STATUS:… » à la suite du type du fichier,
-- ce qui empêchait son aperçu et son téléchargement. Le type d'origine est rendu.
UPDATE document
SET content_type = TRIM(SUBSTRING(content_type FROM 1 FOR POSITION('| AI_STATUS:' IN content_type) - 1))
WHERE content_type LIKE '%| AI_STATUS:%';
