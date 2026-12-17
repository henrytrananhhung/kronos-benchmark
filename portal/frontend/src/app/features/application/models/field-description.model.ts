export type Need = 'Required' | 'Conditional' | 'Optional' | 'Information';

/** One field of a message, for the tables of the Integration Guide. */
export interface FieldDescription {
  /** With dots for groups and [] for lists, such as "users[].data.initialBalance". */
  name: string;
  type: string;
  need: Need;
  meaning: string;
}
