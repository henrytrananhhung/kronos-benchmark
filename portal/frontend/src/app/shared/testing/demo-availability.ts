import { DemoAvailability } from '../models/application.model';

/** The answer of the portal about its demos, with short commands. */
export function demoAvailability(available: boolean): DemoAvailability {
  return {
    available,
    modes: [
      { mode: 'SYNCHRONOUS', id: 'demo', startCommand: null },
      { mode: 'ASYNCHRONOUS', id: 'demo-async', startCommand: 'start demo-async' },
      { mode: 'HYBRID', id: 'demo-hybrid', startCommand: 'start demo-hybrid' },
    ],
  };
}
