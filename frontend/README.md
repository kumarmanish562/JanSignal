# JanSignal Frontend (React + TypeScript + Vite)

## Setup & Local Development
```powershell
cd M:\SpringBoot\Project\JanSignal\frontend
copy .env.example .env.local
npm install
npm run dev
```
- Dev URL: `http://localhost:5173` (proxies `/api` to `http://localhost:8080`).

## Build & Test
```powershell
npm run build   # tsc -b && vite build
npm test        # vitest run
```
