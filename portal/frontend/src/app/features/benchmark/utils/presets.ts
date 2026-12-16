import { Preset } from '../../../shared/models/run.model';

export interface PresetDescription {
  id: Preset;
  name: string;
  official: boolean;
  summary: string;
  details: string[];
}

/** The workloads as they are agreed. The worker has the numbers that count. */
export const PRESETS: PresetDescription[] = [
  {
    id: 'trial',
    name: 'Trial',
    official: false,
    summary: 'Small and adjustable. Shows whether the configuration works.',
    details: ['50 users', '20 operations per second for 15 seconds', 'You can change all numbers'],
  },
  {
    id: 'race',
    name: 'Race',
    official: true,
    summary: 'Everybody wants a space in the same moment.',
    details: [
      '1,000 users, 80 spaces',
      'One attempt each, sent together',
      'Expected: 80 reservations and 920 refusals',
    ],
  },
  {
    id: 'sustained',
    name: 'Sustained load',
    official: true,
    summary: 'Constant load over minutes, run twice.',
    details: [
      '5,000 users',
      '1,500 operations per second for 180 seconds',
      '270,000 operations per run',
    ],
  },
  {
    id: 'full',
    name: 'Full benchmark',
    official: true,
    summary: 'The race, then the sustained load twice.',
    details: ['Three workloads with fresh data each', 'Takes the longest'],
  },
];

export const WORKLOAD_SHARES = [
  { operation: 'Reservations', share: 70, colour: '#257de0' },
  { operation: 'Reading spaces', share: 20, colour: '#f47230' },
  { operation: 'Deposits', share: 10, colour: '#00b894' },
];
