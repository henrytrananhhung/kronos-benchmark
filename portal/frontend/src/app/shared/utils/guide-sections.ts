/** The sections of the Integration Guide, in the order in which a new team needs them. */
export const GUIDE_SECTIONS = [
  { id: 'overview', title: 'What Kronos does', group: 'Start here' },
  { id: 'walkthrough', title: 'Complete walkthrough', group: 'Start here' },
  { id: 'before-you-begin', title: 'Before you begin', group: 'Start here' },
  { id: 'what-to-implement', title: 'What your application needs', group: 'Start here' },
  { id: 'references', title: 'Technical references (OpenAPI)', group: 'Start here' },
  { id: 'management-api', title: 'Rules for all three', group: 'APIs that you add' },
  { id: 'seed', title: 'Seed', group: 'APIs that you add' },
  { id: 'audit', title: 'Audit', group: 'APIs that you add' },
  { id: 'cleanup', title: 'Cleanup', group: 'APIs that you add' },
  { id: 'authentication', title: 'Authentication', group: 'Connect your application' },
  { id: 'formats', title: 'Standard or custom format', group: 'Connect your application' },
  { id: 'business-apis', title: 'Business APIs', group: 'Connect your application' },
  { id: 'tools', title: 'Tools for development', group: 'Connect your application' },
  { id: 'trial', title: 'Integration trial', group: 'Test and read results' },
  { id: 'benchmarks', title: 'Official and custom benchmarks', group: 'Test and read results' },
  { id: 'reports', title: 'Understanding reports', group: 'Test and read results' },
  { id: 'monitoring', title: 'Infrastructure monitoring', group: 'Test and read results' },
  { id: 'troubleshooting', title: 'Troubleshooting', group: 'Help' },
] as const;

export type GuideSectionId = (typeof GUIDE_SECTIONS)[number]['id'];

/** The title of a section. An unknown address shows the first section. */
export function guideTitle(id: string): string {
  return (GUIDE_SECTIONS.find((section) => section.id === id) ?? GUIDE_SECTIONS[0]).title;
}
