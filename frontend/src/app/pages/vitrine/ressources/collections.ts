import { AIDE } from './aide.content';
import { COURS_CRM } from './cours-crm.content';
import { FORMATION } from './formation.content';
import { Collection, CollectionKey } from './ressources.model';

export const COLLECTIONS: Record<CollectionKey, Collection> = {
  aide: AIDE,
  formation: FORMATION,
  'cours-crm': COURS_CRM,
};
