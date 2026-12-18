// Test only, loaded with --import: Node.js reports macOS, so the guard's macOS rules run on Linux, whose paths are POSIX too.
Object.defineProperty(process, 'platform', { value: 'darwin' });
