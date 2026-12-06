import { expect, test, type Page } from '@playwright/test';
import {
  DAY,
  PREVIOUS_DAY,
  accountsResponse,
  brilliants,
  compareResponse,
  completedTrainingPlan,
  followUp,
  insights,
  narrative,
  puzzles,
  trainingPlan,
} from './fixtures';

const practiceGame = {
  id: 'practice-1',
  fen: 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1',
  playerColor: 'WHITE' as const,
  turn: 'WHITE' as const,
  rating: 1200,
  status: 'ACTIVE' as const,
  result: null,
  message: 'New game. You are White.',
  moves: [],
};

interface StubOptions {
  refreshError?: boolean;
}

/** Stubs every coach endpoint and records request bodies for assertions. */
async function stubCoachApi(page: Page, options: StubOptions = {}) {
  const postBodies: { path: string; body: unknown }[] = [];
  const authHeaders: (string | undefined)[] = [];

  await page.route('**/api/coach/**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    const method = request.method();

    authHeaders.push(request.headers()['authorization']);
    if (method === 'POST') {
      postBodies.push({ path, body: request.postDataJSON() });
    }

    const fulfill = (json: unknown) => route.fulfill({ status: 200, json });

    if (path === '/api/coach/accounts') {
      return fulfill(accountsResponse);
    }
    if (path === '/api/coach/refresh' && method === 'POST') {
      if (options.refreshError) {
        return route.fulfill({
          status: 403,
          json: { code: 'DEMO_READ_ONLY', message: 'Demo mode is read-only. Ask the owner for access.' },
        });
      }
      return fulfill(accountsResponse.refresh);
    }
    if (path === '/api/coach/install') {
      return fulfill({});
    }
    if (path === '/api/coach/insights') {
      const date = url.searchParams.get('date') ?? DAY;
      return fulfill({ ...insights, date });
    }
    if (path === '/api/coach/narrative' && method === 'GET') {
      return fulfill(narrative);
    }
    if (path === '/api/coach/narrative/follow-up' && method === 'POST') {
      return fulfill(followUp);
    }
    if (path === '/api/coach/training' && method === 'GET') {
      return fulfill(trainingPlan);
    }
    if (path === '/api/coach/training/complete' && method === 'POST') {
      return fulfill(completedTrainingPlan);
    }
    if (path === '/api/coach/brilliants') {
      return fulfill(brilliants);
    }
    if (path === '/api/coach/compare') {
      return fulfill(
        compareResponse(
          url.searchParams.get('from') ?? PREVIOUS_DAY,
          url.searchParams.get('to') ?? DAY,
        ),
      );
    }
    if (path === '/api/coach/puzzles' && method === 'GET') {
      return fulfill(puzzles);
    }
    if (path === '/api/coach/practice/games' && method === 'POST') {
      return fulfill(practiceGame);
    }

    return route.fulfill({ status: 404, json: { message: `Unstubbed endpoint ${method} ${path}` } });
  });

  return { postBodies, authHeaders };
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    sessionStorage.setItem('hermes_token', 'e2e-token');
  });
});

test('the daily coach flow loads insights and drives every tab', async ({ page }) => {
  const { postBodies, authHeaders } = await stubCoachApi(page);

  await page.goto('/coach');

  // The auth guard must accept the stored token and keep us on the coach page.
  await expect(page.getByRole('heading', { name: 'Coach', exact: true })).toBeVisible();
  await expect(page).toHaveURL(/\/coach$/);

  // Accounts strip and summary.
  await expect(page.getByText('Adam3zwa')).toBeVisible();
  await expect(page.getByText('Adam_Rise')).toBeVisible();
  await expect(page.getByText('Games on 2026-12-05')).toBeVisible();
  await expect(page.getByText('12', { exact: true }).first()).toBeVisible();

  // Opening repertoire and session/tilt report.
  await expect(page.getByRole('heading', { name: 'Opening repertoire' })).toBeVisible();
  await expect(page.getByText('B01', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Sessions & tilt' })).toBeVisible();
  await expect(page.getByText(/blunder more after three straight losses/)).toBeVisible();

  // Complete a training drill and see the state update.
  await page.getByRole('button', { name: 'Mark Tactics complete' }).click();
  await expect(page.getByRole('button', { name: 'Mark Tactics complete' })).toHaveText('Done');
  expect(postBodies).toContainEqual({
    path: '/api/coach/training/complete',
    body: { drillId: 'TACTICS', date: DAY, minRating: null, maxRating: null },
  });

  // Narrative and the trailing-week comparison.
  await expect(page.getByRole('heading', { name: 'Conversational coach' })).toBeVisible();
  await expect(page.getByText('Slow down after a losing run')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Last 7 days' })).toBeVisible();
  await expect(page.getByText(/Previous week: 18 games/)).toBeVisible();

  // Constrained follow-up question.
  await page.getByLabel('Ask the coach').fill('How are my tactics?');
  await page.getByRole('button', { name: 'Ask', exact: true }).click();
  await expect(page.getByText(/Tactics are your weakest axis/)).toBeVisible();
  expect(postBodies).toContainEqual({
    path: '/api/coach/narrative/follow-up',
    body: { question: 'How are my tactics?', date: DAY, minRating: null, maxRating: null },
  });

  // Brilliant gallery replay.
  await page.getByRole('tab', { name: 'Gallery' }).click();
  await expect(page.getByRole('heading', { name: 'Brilliant gallery' })).toBeVisible();
  await page.getByRole('button', { name: /26\. Nxf7/ }).click();
  await expect(page.getByText(/full destination risk still wins material/)).toBeVisible();
  await page.getByRole('button', { name: 'Show after the move' }).click();
  await expect(page.getByRole('button', { name: 'Show before the move' })).toBeVisible();

  // Compare two days.
  await page.getByRole('tab', { name: 'Compare' }).click();
  await expect(page.getByRole('heading', { name: 'Compare two days' })).toBeVisible();
  await expect(page.getByRole('heading', { name: '2026-12-05', exact: true }).first()).toBeVisible();
  await expect(page.getByRole('row', { name: /Average CPL/ })).toBeVisible();

  // Puzzle queue.
  await page.getByRole('tab', { name: /Puzzles/ }).click();
  await expect(page.getByRole('heading', { name: 'Puzzle trainer' })).toBeVisible();
  await expect(page.getByText('1 due')).toBeVisible();
  await page.getByRole('button', { name: /BRILLIANT/ }).first().click();
  await expect(page.getByText('White to find the best move')).toBeVisible();

  // Practice game start (read-only mode would reject this).
  await page.getByRole('tab', { name: 'Practice' }).click();
  await page.getByRole('button', { name: 'New practice game' }).click();
  await expect(page.getByText('You are White · engine 1200')).toBeVisible();
  await expect(page.getByText('Your move', { exact: true })).toBeVisible();

  // Every coach call carried the bearer token.
  expect(authHeaders.length).toBeGreaterThan(0);
  expect(new Set(authHeaders)).toEqual(new Set(['Bearer e2e-token']));
});

test('read-only demo mode surfaces the server message on refresh', async ({ page }) => {
  await stubCoachApi(page, { refreshError: true });

  await page.goto('/coach');
  await expect(page.getByRole('heading', { name: 'Coach', exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Refresh games' }).click();

  await expect(page.getByRole('alert')).toContainText('Demo mode is read-only');
});
