/**
 * Test Data Fixtures for the Plan Pin E2E tests
 *
 * A trip to fill a form with.
 */

export interface TestTrip {
  title: string;
  description: string;
  startDate: string;
  endDate: string;
  coverUrl?: string;
}

/**
 * Generate a random trip with unique title
 */
export function generateRandomTrip(): TestTrip {
  const now = new Date();
  const startDate = new Date(now.getTime() + 7 * 24 * 60 * 60 * 1000); // 7 days from now
  const endDate = new Date(startDate.getTime() + 3 * 24 * 60 * 60 * 1000); // 3 days trip

  return {
    title: `測試行程 ${Date.now()}`,
    description: '這是一個自動產生的測試行程',
    startDate: startDate.toISOString().split('T')[0],
    endDate: endDate.toISOString().split('T')[0],
  };
}
