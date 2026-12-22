// Relevance classes returned by the AI matching service (level 0-3), calibrated on the
// fine-tuned model's dev set. Keep labels in sync with services/ai-matching/app.py.
const LEVELS = [
  { label: 'Không phù hợp', color: 'default' },
  { label: 'Phù hợp thấp', color: 'warning' },
  { label: 'Phù hợp', color: 'info' },
  { label: 'Rất phù hợp', color: 'success' },
];

export function matchRelevance(level) {
  const index = Number.isInteger(level) ? Math.min(Math.max(level, 0), LEVELS.length - 1) : 0;
  return LEVELS[index];
}

export function formatMatchPercentage(percentage) {
  const value = Number(percentage);
  return Number.isFinite(value) ? `${Math.round(value)}%` : '—';
}
