import { defineConfig } from '@hey-api/openapi-ts';

export default defineConfig({
  input: '../../backend/openapi/openapi.yaml',
  output: 'generated',
  plugins: ['@hey-api/typescript'],
});
