-- Lot T4 : V126 faisait pointer document_workflow.template_id vers contract_template, alors que
-- l'application y range l'identifiant d'un modèle de circuit (workflow_template). Créer un
-- circuit depuis un modèle échouait (clé étrangère), sauf identifiants qui se trouvaient égaux.
-- Les valeurs qui ne désignent aucun modèle de circuit sont effacées avant la nouvelle clé.
ALTER TABLE document_workflow DROP CONSTRAINT IF EXISTS fk_document_workflow_template;
UPDATE document_workflow SET template_id = NULL
    WHERE template_id IS NOT NULL
      AND template_id NOT IN (SELECT id FROM workflow_template);
ALTER TABLE document_workflow ADD CONSTRAINT fk_document_workflow_template
    FOREIGN KEY (template_id) REFERENCES workflow_template(id) ON DELETE SET NULL;
