import { test, expect } from '../fixtures/test';
import { authenticateTestUser, isTestAuthAvailable } from '../fixtures/auth-helper';
import { apiPost, createTestTrip } from '../fixtures/test-setup';

/**
 * AI Chat Widget E2E Tests
 *
 * Test ID mapping:
 * - E2E-CHAT-001: Chat button visible on trip page
 * - E2E-CHAT-002: Open/close chat window
 * - E2E-CHAT-003: Send message and receive reply
 * - E2E-CHAT-004: Character counter
 * - E2E-CHAT-005: Empty message cannot be sent
 * - E2E-CHAT-006: Chat API requires authentication
 */

test.describe('AI Chat Widget', () => {
  let tripId: string;

  test.beforeEach(async ({ page }) => {
    const isAvailable = await isTestAuthAvailable(page);
    if (!isAvailable) {
      test.skip(true, 'Test auth endpoint not available');
    }
    await authenticateTestUser(page);
    tripId = await createTestTrip(page);
  });

  test.describe('E2E-CHAT-001: Chat Button Visibility', () => {
    test('chat toggle button is visible on trip detail page', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      const chatBtn = page.locator('#chat-toggle-btn');
      await expect(chatBtn).toBeVisible();
      await expect(chatBtn).toHaveAttribute('aria-label', '開啟 AI 旅遊助手');
    });

    test('chat toggle button is visible on activities page', async ({ page }) => {
      await page.goto(`/trips/${tripId}/activities`);
      await page.waitForLoadState('networkidle');

      const chatBtn = page.locator('#chat-toggle-btn');
      await expect(chatBtn).toBeVisible();
    });

    // The todos page does not include the chat widget (only the trip overview and the
    // activity list do). The assistant entry moves to the page header in phase 3.8 of the
    // UI refactor, which puts it on every trip page; enable this test then.
    test.fixme('chat toggle button is visible on todos page', async ({ page }) => {
      await page.goto(`/trips/${tripId}/todos`);
      await page.waitForLoadState('networkidle');

      const chatBtn = page.locator('#chat-toggle-btn');
      await expect(chatBtn).toBeVisible();
    });
  });

  test.describe('E2E-CHAT-002: Open/Close Chat Window', () => {
    test('clicking toggle button opens chat window', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      const chatWindow = page.getByTestId('chat-panel');
      const toggle = page.getByTestId('chat-toggle');

      // Chat window starts closed
      await expect(chatWindow).toHaveAttribute('data-state', 'closed');
      await expect(toggle).toHaveAttribute('aria-expanded', 'false');

      // Click toggle button to open
      await toggle.click();

      // Chat window is open and usable; the floating button gives way to the panel
      await expect(chatWindow).toHaveAttribute('data-state', 'open');
      await expect(page.getByTestId('chat-input')).toBeVisible();
      await expect(page.getByTestId('chat-close')).toBeVisible();
      await expect(toggle).toBeHidden();
    });

    test('close button closes chat window', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      const chatWindow = page.getByTestId('chat-panel');
      const toggle = page.getByTestId('chat-toggle');

      // Open
      await toggle.click();
      await expect(chatWindow).toHaveAttribute('data-state', 'open');

      // Close with the button inside the panel (the floating button is hidden while open)
      await page.getByTestId('chat-close').click();
      await expect(chatWindow).toHaveAttribute('data-state', 'closed');

      // The floating button is back
      await expect(toggle).toBeVisible();
      await expect(toggle).toHaveAttribute('aria-expanded', 'false');
    });

    test('chat window shows welcome message', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      await page.click('#chat-toggle-btn');

      // Welcome message should be visible
      const welcomeMsg = page.locator('#chat-messages').locator('text=WeGo 旅遊助手');
      await expect(welcomeMsg).toBeVisible();
    });

    test('chat input is focused after opening', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      await page.click('#chat-toggle-btn');

      // Input should be focused
      const chatInput = page.locator('#chat-input');
      await expect(chatInput).toBeFocused();
    });
  });

  test.describe('E2E-CHAT-003: Send Message and Receive Reply', () => {
    test('can send a message and receive bot reply', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      // Open chat
      await page.click('#chat-toggle-btn');

      // Type a message
      const chatInput = page.locator('#chat-input');
      await chatInput.fill('推薦一家好吃的餐廳');

      // Send button should be enabled
      const sendBtn = page.locator('#chat-send-btn');
      await expect(sendBtn).toBeEnabled();

      // Click send
      await sendBtn.click();

      // User message should appear
      const userMsg = page.getByTestId('chat-message-user').last();
      await expect(userMsg).toContainText('推薦一家好吃的餐廳');

      // Loading dots should appear briefly
      const loadingDots = page.locator('#chat-loading-dots');
      // Dots may disappear quickly with mock, so just check the flow completes

      // Bot reply should eventually appear (mock returns quickly)
      // Wait for a bot reply bubble (the second bot message, after the welcome message)
      const botReply = page.getByTestId('chat-message-bot').nth(1);
      await expect(botReply).toBeVisible({ timeout: 40000 });

      // Input should be re-enabled after reply
      await expect(chatInput).toBeEnabled({ timeout: 40000 });
    });

    test('can send message with Enter key', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      await page.click('#chat-toggle-btn');

      const chatInput = page.locator('#chat-input');
      await chatInput.fill('附近有什麼景點');
      await chatInput.press('Enter');

      // User message should appear
      const userMsg = page.getByTestId('chat-message-user').last();
      await expect(userMsg).toContainText('附近有什麼景點');

      // Wait for bot reply
      const botReplies = page.getByTestId('chat-message-bot');
      await expect(botReplies).toHaveCount(2, { timeout: 40000 }); // welcome + reply
    });
  });

  test.describe('E2E-CHAT-004: Character Counter', () => {
    test('character counter updates as user types', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      await page.click('#chat-toggle-btn');

      const charCount = page.locator('#chat-char-count');
      await expect(charCount).toHaveText('0/500');

      // Type some text
      const chatInput = page.locator('#chat-input');
      await chatInput.fill('Hello');

      await expect(charCount).toHaveText('5/500');
    });

    test('character counter turns red near limit', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      await page.click('#chat-toggle-btn');

      const chatInput = page.locator('#chat-input');
      const charCount = page.locator('#chat-char-count');

      // Type 450+ chars (90% of 500)
      const longText = 'a'.repeat(460);
      await chatInput.fill(longText);

      await expect(charCount).toHaveText('460/500');
      await expect(charCount).toHaveAttribute('data-state', 'limit');
    });
  });

  test.describe('E2E-CHAT-005: Empty Message Validation', () => {
    test('send button is disabled when input is empty', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      await page.click('#chat-toggle-btn');

      const sendBtn = page.locator('#chat-send-btn');
      await expect(sendBtn).toBeDisabled();
    });

    test('send button enables when text is entered', async ({ page }) => {
      await page.goto(`/trips/${tripId}`);
      await page.waitForLoadState('networkidle');

      await page.click('#chat-toggle-btn');

      const sendBtn = page.locator('#chat-send-btn');
      const chatInput = page.locator('#chat-input');

      await expect(sendBtn).toBeDisabled();

      await chatInput.fill('test');
      await expect(sendBtn).toBeEnabled();

      // Clear input
      await chatInput.fill('');
      await expect(sendBtn).toBeDisabled();
    });
  });
});

test.describe('Chat API Integration', () => {
  test('POST /api/trips/{id}/chat requires authentication', async ({ request }) => {
    const response = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/chat', {
      data: { message: 'Hello' },
      headers: { 'Content-Type': 'application/json' },
    });

    // Should return 401/403 (unauthenticated)
    expect([401, 403]).toContain(response.status());
  });

  test('POST /api/trips/{id}/chat validates message', async ({ page }) => {
    const isAvailable = await isTestAuthAvailable(page);
    if (!isAvailable) {
      test.skip(true, 'Test auth endpoint not available');
    }
    await authenticateTestUser(page);
    const tripId = await createTestTrip(page);

    // Send empty message
    const result = await apiPost(page, `/api/trips/${tripId}/chat`, { message: '' });
    expect(result.status).toBe(400);
  });
});
