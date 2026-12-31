import { defineConfig } from '@hey-api/openapi-ts';

export default defineConfig({
  input: '../../backend/openapi/openapi.json',
  output: 'generated',
  plugins: ['@hey-api/typescript'],
});
