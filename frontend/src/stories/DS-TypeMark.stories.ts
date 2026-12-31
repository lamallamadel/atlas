import type { Meta, StoryObj } from '@storybook/angular';
import { DsTypeMarkComponent } from '../app/design-system/primitives/ds-type-mark/ds-type-mark.component';

export default {
  title: 'Design System/Primitives/DsTypeMark',
  component: DsTypeMarkComponent,
  tags: ['autodocs'],
  argTypes: {
    icon: { control: 'select', options: ['search', 'building', 'user', 'monitor', 'folder'] },
    tone: { control: 'select', options: ['marine', 'copper', 'neutral'] },
    size: { control: 'select', options: ['xs', 'md', 'lg'] },
  },
} as Meta<DsTypeMarkComponent>;

type Story = StoryObj<DsTypeMarkComponent>;

/** Qui cherche un bien : acquéreur, locataire. */
export const Marine: Story = {
  args: { icon: 'search', tone: 'marine', size: 'md' },
};

/** Qui confie un bien : vendeur, bailleur. */
export const Copper: Story = {
  args: { icon: 'building', tone: 'copper', size: 'md' },
};

/** Ni l'un ni l'autre : prospect, démo. */
export const Neutral: Story = {
  args: { icon: 'user', tone: 'neutral', size: 'md' },
};

export const Small: Story = {
  args: { icon: 'search', tone: 'marine', size: 'xs' },
};

export const Large: Story = {
  args: { icon: 'building', tone: 'copper', size: 'lg' },
};

/** Le repère ne s'emploie jamais seul : le libellé est écrit à côté. */
export const WithLabel: Story = {
  render: () => ({
    template: `
      <div style="display:flex;flex-direction:column;gap:12px;font-family:var(--ds-font-body);color:var(--ds-text)">
        <span style="display:inline-flex;align-items:center;gap:10px"><ds-type-mark icon="search" tone="marine" /> Achat · Acquéreur</span>
        <span style="display:inline-flex;align-items:center;gap:10px"><ds-type-mark icon="search" tone="marine" /> Location · Locataire</span>
        <span style="display:inline-flex;align-items:center;gap:10px"><ds-type-mark icon="building" tone="copper" /> Mandat de vente · Vendeur</span>
        <span style="display:inline-flex;align-items:center;gap:10px"><ds-type-mark icon="building" tone="copper" /> Mandat de location · Bailleur</span>
        <span style="display:inline-flex;align-items:center;gap:10px"><ds-type-mark icon="user" tone="neutral" /> Prospect · Client</span>
        <span style="display:inline-flex;align-items:center;gap:10px"><ds-type-mark icon="monitor" tone="neutral" /> Démo B2B · Agence</span>
      </div>`,
  }),
};
