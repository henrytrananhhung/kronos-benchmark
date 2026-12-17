import { Preset, RunCategory } from '../../../shared/models/run.model';

export interface PresetDescription {
  id: Preset;
  name: string;
  category: RunCategory;
  summary: string;
}

/** Words only. The numbers come from the backend, which plans every workload. */
export const PRESETS: PresetDescription[] = [
  {
    id: 'trial',
    name: 'Integration trial',
    category: 'TRIAL',
    summary:
      'Does the setup fit the application? Small and fixed. It says nothing about performance.',
  },
  {
    id: 'race',
    name: 'Race',
    category: 'OFFICIAL',
    summary: 'Is each space given only once when everybody wants one at the same moment? Fixed.',
  },
  {
    id: 'sustained',
    name: 'Sustained load',
    category: 'OFFICIAL',
    summary:
      'Does the application keep up over minutes? Rate and duration are fixed, some settings can change.',
  },
  {
    id: 'full',
    name: 'Full benchmark',
    category: 'OFFICIAL',
    summary: 'The race, then the sustained load. Takes the longest.',
  },
  {
    id: 'custom',
    name: 'Custom',
    category: 'CUSTOM',
    summary: 'Your own numbers, within the limits of the runner. Never official.',
  },
];

export const CATEGORY_LABELS: Record<RunCategory, string> = {
  TRIAL: 'not official',
  OFFICIAL: 'official',
  CUSTOM: 'custom, never official',
};

export const CATEGORY_NAMES: Record<RunCategory, string> = {
  TRIAL: 'Integration trial',
  OFFICIAL: 'Official benchmark',
  CUSTOM: 'Custom benchmark',
};

/** The colours of the operations, the same in the form and in the reports. */
export const OPERATION_COLOURS = { reserve: '#257de0', spaces: '#f47230', deposit: '#00b894' };
