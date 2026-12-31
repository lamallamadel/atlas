import type { Meta, StoryObj } from '@storybook/angular';
import { DsProgressBarComponent } from '../app/design-system/primitives/ds-progress-bar/ds-progress-bar.component';

export default {
  title: 'Design System/Primitives/DsProgressBar',
  component: DsProgressBarComponent,
  tags: ['autodocs'],
  argTypes: {
    variant: { control: 'select', options: ['primary', 'success', 'warning', 'error', 'neutral'] },
    mode: { control: 'select', options: ['determinate', 'indeterminate', 'buffer'] },
    value: { control: { type: 'range', min: 0, max: 100 } },
    bufferValue: { control: { type: 'range', min: 0, max: 100 } },
  },
} as Meta<DsProgressBarComponent>;

type Story = StoryObj<DsProgressBarComponent>;

export const Primary: Story = { args: { label: 'Pièces reçues : 1 sur 3', value: 33, variant: 'primary' } };
export const Success: Story = { args: { label: 'Pièces reçues : 3 sur 3', value: 100, variant: 'success' } };
export const Warning: Story = { args: { label: 'Essai : 3 jours restants', value: 80, variant: 'warning' } };
export const ErrorState: Story = { args: { label: 'Envoi interrompu', value: 45, variant: 'error' } };
export const Neutral: Story = { args: { label: 'Progression', value: 50, variant: 'neutral' } };
export const Indeterminate: Story = { args: { label: 'Chargement', mode: 'indeterminate' } };
export const Buffer: Story = { args: { label: 'Envoi du fichier', mode: 'buffer', value: 40, bufferValue: 70 } };

/** Les cinq teintes côte à côte, sur le fond de l'application. */
export const AllVariants: Story = {
  render: () => ({
    template: `
      <div style="display:flex;flex-direction:column;gap:16px;padding:16px;max-width:360px;background:var(--ds-bg)">
        <ds-progress-bar label="Primaire" [value]="33" variant="primary"></ds-progress-bar>
        <ds-progress-bar label="Réussi" [value]="100" variant="success"></ds-progress-bar>
        <ds-progress-bar label="Attention" [value]="80" variant="warning"></ds-progress-bar>
        <ds-progress-bar label="Erreur" [value]="45" variant="error"></ds-progress-bar>
        <ds-progress-bar label="Neutre" [value]="50" variant="neutral"></ds-progress-bar>
      </div>
    `,
    moduleMetadata: { imports: [DsProgressBarComponent] },
  }),
};
