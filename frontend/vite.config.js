import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.js',
    globals: true,
    // Allow Ant Design interaction tests to finish on slower local/CI runners.
    testTimeout: 15000,
    // Limit simultaneous jsdom/Ant Design renders on CI runners.
    maxWorkers: 2,
  },
})
