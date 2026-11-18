/**
 * WeGo - Todo JavaScript Module
 *
 * @contract
 *   - Provides API methods for todo CRUD operations
 *   - Provides UI methods for rendering and interactions
 *   - Integrates with global Toast, Modal, Loading utilities from app.js
 */

/**
 * Todo API client for backend communication.
 *
 * @contract
 *   - All methods return Promises
 *   - All methods use TRIP_ID from window context
 *   - Handles API response format: { success, data, message, errorCode }
 */
const TodoApi = {
    /**
     * Gets the base URL for todo API endpoints.
     * @returns {string} Base API URL
     */
    getBaseUrl() {
        return `/api/trips/${window.TRIP_ID}/todos`;
    },

    /**
     * Gets CSRF token from meta tag.
     * Delegates to WeGo.getCsrfToken shared utility.
     * @returns {string} CSRF token
     */
    getCsrfToken() {
        return WeGo.getCsrfToken();
    },

    /**
     * Gets CSRF header name from meta tag.
     * Delegates to WeGo.getCsrfHeader shared utility.
     * @returns {string} CSRF header name
     */
    getCsrfHeader() {
        return WeGo.getCsrfHeader();
    },

    /**
     * Lists all todos for the current trip.
     *
     * @contract
     *   - pre: window.TRIP_ID is set
     *   - post: returns array of TodoResponse objects
     *   - calls: GET /api/trips/{tripId}/todos
     *
     * @returns {Promise<Array>} List of todos
     */
    async list() {
        try {
            const response = await fetch(this.getBaseUrl(), {
                method: 'GET',
                headers: {
                    'Accept': 'application/json'
                },
                credentials: 'same-origin'
            });

            const result = await response.json();

            if (!response.ok || !result.success) {
                throw new Error(result.message || 'Failed to load todos');
            }

            return result.data;
        } catch (error) {
            throw error;
        }
    },

    /**
     * Creates a new todo.
     *
     * @contract
     *   - pre: data.title is required
     *   - post: returns created TodoResponse
     *   - calls: POST /api/trips/{tripId}/todos
     *
     * @param {Object} data - Todo creation data
     * @param {string} data.title - Todo title (required)
     * @param {string} [data.description] - Todo description
     * @param {string} [data.assigneeId] - Assignee user ID
     * @param {string} [data.dueDate] - Due date (YYYY-MM-DD)
     * @returns {Promise<Object>} Created todo
     */
    async create(data) {
        try {
            const response = await fetch(this.getBaseUrl(), {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'Accept': 'application/json',
                    [this.getCsrfHeader()]: this.getCsrfToken()
                },
                credentials: 'same-origin',
                body: JSON.stringify(data)
            });

            const result = await response.json();

            if (!response.ok || !result.success) {
                throw new Error(result.message || 'Failed to create todo');
            }

            return result.data;
        } catch (error) {
            throw error;
        }
    },

    /**
     * Updates an existing todo.
     *
     * @contract
     *   - pre: todoId is valid UUID
     *   - post: returns updated TodoResponse
     *   - calls: PUT /api/trips/{tripId}/todos/{todoId}
     *
     * @param {string} todoId - Todo ID
     * @param {Object} data - Update data
     * @returns {Promise<Object>} Updated todo
     */
    async update(todoId, data) {
        try {
            const response = await fetch(`${this.getBaseUrl()}/${todoId}`, {
                method: 'PUT',
                headers: {
                    'Content-Type': 'application/json',
                    'Accept': 'application/json',
                    [this.getCsrfHeader()]: this.getCsrfToken()
                },
                credentials: 'same-origin',
                body: JSON.stringify(data)
            });

            const result = await response.json();

            if (!response.ok || !result.success) {
                throw new Error(result.message || 'Failed to update todo');
            }

            return result.data;
        } catch (error) {
            throw error;
        }
    },

    /**
     * Deletes a todo.
     *
     * @contract
     *   - pre: todoId is valid UUID
     *   - post: todo is removed
     *   - calls: DELETE /api/trips/{tripId}/todos/{todoId}
     *
     * @param {string} todoId - Todo ID to delete
     * @returns {Promise<void>}
     */
    async delete(todoId) {
        try {
            const response = await fetch(`${this.getBaseUrl()}/${todoId}`, {
                method: 'DELETE',
                headers: {
                    'Accept': 'application/json',
                    [this.getCsrfHeader()]: this.getCsrfToken()
                },
                credentials: 'same-origin'
            });

            const result = await response.json();

            if (!response.ok || !result.success) {
                throw new Error(result.message || 'Failed to delete todo');
            }
        } catch (error) {
            throw error;
        }
    },

    /**
     * Gets a single todo by ID.
     *
     * @contract
     *   - pre: todoId is valid UUID
     *   - post: returns TodoResponse
     *   - calls: GET /api/trips/{tripId}/todos/{todoId}
     *
     * @param {string} todoId - Todo ID
     * @returns {Promise<Object>} Todo data
     */
    async get(todoId) {
        try {
            const response = await fetch(`${this.getBaseUrl()}/${todoId}`, {
                method: 'GET',
                headers: {
                    'Accept': 'application/json'
                },
                credentials: 'same-origin'
            });

            const result = await response.json();

            if (!response.ok || !result.success) {
                throw new Error(result.message || 'Failed to get todo');
            }

            return result.data;
        } catch (error) {
            throw error;
        }
    }
};

/**
 * Todo UI controller for DOM manipulation and user interactions.
 *
 * @contract
 *   - Uses TodoApi for data operations
 *   - Uses Toast, Modal, Loading from app.js
 *   - Manages filter state and the create/edit dialog
 *   - Status changes are not handled here: each row's toggle is a form that htmx posts,
 *     and the server answers with the updated row (templates/todo/fragments.html)
 */
const TodoUI = {
    currentFilter: 'all',
    editingTodoId: null,

    /**
     * Initializes the Todo UI module.
     *
     * @contract
     *   - post: Event listeners are set up
     *   - post: Modal is initialized
     *   - calledBy: DOMContentLoaded
     */
    init() {
        // Initialize modal close handlers
        const modal = document.getElementById('todo-modal');
        if (modal) {
            const backdrop = modal.querySelector('[data-modal-backdrop]');
            if (backdrop) {
                backdrop.addEventListener('click', () => {
                    Modal.close('todo-modal');
                });
            }
        }

        // Keyboard shortcut to close modal
        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape') {
                const modal = document.getElementById('todo-modal');
                if (modal && !modal.classList.contains('hidden')) {
                    Modal.close('todo-modal');
                }
            }
        });
    },

    /**
     * Filters todos by status.
     *
     * @contract
     *   - pre: filter is 'all', 'PENDING', 'IN_PROGRESS', or 'COMPLETED'
     *   - post: Only matching todos are visible
     *   - post: Filter tabs are updated
     *
     * @param {string} filter - Status filter
     */
    filterTodos(filter) {
        this.currentFilter = filter;

        // Update filter tabs
        document.querySelectorAll('.filter-tab').forEach(tab => {
            if (tab.dataset.filter === filter) {
                tab.classList.add('active');
            } else {
                tab.classList.remove('active');
            }
        });

        // Filter todo items
        const todoItems = document.querySelectorAll('.todo-item');
        let visibleCount = 0;

        todoItems.forEach(item => {
            const status = item.dataset.status;
            const shouldShow = filter === 'all' || status === filter;

            if (shouldShow) {
                item.classList.remove('hidden');
                visibleCount++;
            } else {
                item.classList.add('hidden');
            }
        });

        // Show/hide empty state and no results state
        const emptyState = document.getElementById('empty-state');
        const noResultsState = document.getElementById('no-results-state');
        const todoList = document.getElementById('todo-list');

        if (todoItems.length === 0) {
            // Original empty state - no todos at all
            if (emptyState) emptyState.classList.remove('hidden');
            if (noResultsState) noResultsState.classList.add('hidden');
        } else if (visibleCount === 0) {
            // Filter resulted in no matches
            if (emptyState) emptyState.classList.add('hidden');
            if (noResultsState) noResultsState.classList.remove('hidden');
        } else {
            // Show todo list
            if (emptyState) emptyState.classList.add('hidden');
            if (noResultsState) noResultsState.classList.add('hidden');
        }
    },

    /**
     * Shows the create todo modal.
     *
     * @contract
     *   - post: Modal is open with empty form
     *   - post: editingTodoId is null
     */
    showCreateModal() {
        this.editingTodoId = null;

        // Reset form
        const form = document.getElementById('todo-form');
        if (form) {
            form.reset();
        }

        // Update modal title
        const title = document.getElementById('modal-title');
        if (title) {
            title.textContent = '新增待辦事項';
        }

        // Hide status field and delete button for create
        const statusField = document.getElementById('status-field');
        const deleteBtn = document.getElementById('delete-btn');
        if (statusField) statusField.classList.add('hidden');
        if (deleteBtn) deleteBtn.classList.add('hidden');

        // Clear hidden id field
        const idField = document.getElementById('todo-id');
        if (idField) idField.value = '';

        // Update submit button text
        const submitBtn = document.getElementById('submit-btn');
        if (submitBtn) {
            submitBtn.textContent = '新增';
        }

        // Clear flatpickr due date
        const dueDateInput = document.getElementById('todo-due-date');
        if (dueDateInput && dueDateInput._flatpickr) {
            dueDateInput._flatpickr.clear();
        }

        // Open modal
        Modal.open('todo-modal');

        // Focus on title input
        setTimeout(() => {
            const titleInput = document.getElementById('todo-title');
            if (titleInput) titleInput.focus();
        }, 100);
    },

    /**
     * Shows the edit todo modal.
     *
     * @contract
     *   - pre: todoId is valid
     *   - post: Modal is open with todo data populated
     *   - post: editingTodoId is set
     *
     * @param {string} todoId - Todo ID to edit
     */
    async showEditModal(todoId) {
        if (!window.CAN_EDIT) return;

        this.editingTodoId = todoId;

        try {
            const todo = await TodoApi.get(todoId);

            // Populate form
            const form = document.getElementById('todo-form');
            if (form) {
                document.getElementById('todo-id').value = todo.id;
                document.getElementById('todo-title').value = todo.title || '';
                document.getElementById('todo-description').value = todo.description || '';
                document.getElementById('todo-assignee').value = todo.assigneeId || '';
                const dueDateInput = document.getElementById('todo-due-date');
                if (dueDateInput._flatpickr) {
                    dueDateInput._flatpickr.setDate(todo.dueDate || '', false);
                } else {
                    dueDateInput.value = todo.dueDate || '';
                }
                document.getElementById('todo-status').value = todo.status || 'PENDING';
            }

            // Update modal title
            const title = document.getElementById('modal-title');
            if (title) {
                title.textContent = '編輯待辦事項';
            }

            // Show status field and delete button for edit
            const statusField = document.getElementById('status-field');
            const deleteBtn = document.getElementById('delete-btn');
            if (statusField) statusField.classList.remove('hidden');
            if (deleteBtn) deleteBtn.classList.remove('hidden');

            // Update submit button text
            const submitBtn = document.getElementById('submit-btn');
            if (submitBtn) {
                submitBtn.textContent = '儲存';
            }

            // Open modal
            Modal.open('todo-modal');

        } catch (error) {
            Toast.error('無法載入待辦事項');
        }
    },

    /**
     * Handles form submission for create/update.
     *
     * @contract
     *   - pre: form is valid
     *   - post: Todo is created or updated
     *   - post: Page reloads on success
     *
     * @param {Event} event - Form submit event
     */
    async handleSubmit(event) {
        event.preventDefault();

        const form = event.target;
        const submitBtn = document.getElementById('submit-btn');

        // Get form data
        const formData = new FormData(form);
        const data = {
            title: formData.get('title')?.trim(),
            description: formData.get('description')?.trim() || null,
            assigneeId: formData.get('assigneeId') || null,
            dueDate: formData.get('dueDate') || null
        };

        // Validate
        if (!data.title) {
            Toast.error('請輸入標題');
            document.getElementById('todo-title')?.focus();
            return;
        }

        // Start loading
        if (submitBtn) {
            Loading.start(submitBtn);
        }

        try {
            if (this.editingTodoId) {
                // Update existing
                data.status = formData.get('status') || 'PENDING';

                // Handle clearing assignee
                if (!data.assigneeId) {
                    data.clearAssignee = true;
                }

                // Handle clearing due date
                if (!data.dueDate) {
                    data.clearDueDate = true;
                }

                await TodoApi.update(this.editingTodoId, data);
                Toast.success('待辦事項已更新');
            } else {
                // Create new
                await TodoApi.create(data);
                Toast.success('待辦事項已建立');
            }

            // Close modal and reload
            Modal.close('todo-modal');

            // Reload page to show updated list
            setTimeout(() => {
                window.location.reload();
            }, 500);

        } catch (error) {
            Toast.error(error.message || '操作失敗');
        } finally {
            if (submitBtn) {
                Loading.stop(submitBtn);
            }
        }
    },

    /**
     * Deletes the currently editing todo.
     *
     * @contract
     *   - pre: editingTodoId is set
     *   - post: Todo is deleted
     *   - post: Page reloads on success
     */
    async deleteTodo() {
        if (!this.editingTodoId || !window.CAN_EDIT) return;

        // Confirm deletion
        if (!confirm('確定要刪除這個待辦事項嗎？')) {
            return;
        }

        const deleteBtn = document.getElementById('delete-btn');
        if (deleteBtn) {
            Loading.start(deleteBtn);
        }

        try {
            await TodoApi.delete(this.editingTodoId);
            Toast.success('待辦事項已刪除');

            // Close modal and reload
            Modal.close('todo-modal');

            setTimeout(() => {
                window.location.reload();
            }, 500);

        } catch (error) {
            Toast.error('無法刪除待辦事項');
        } finally {
            if (deleteBtn) {
                Loading.stop(deleteBtn);
            }
        }
    },
};

// Initialize on DOM ready
document.addEventListener('DOMContentLoaded', () => {
    TodoUI.init();

    // Expose to global scope
    window.TodoApi = TodoApi;
    window.TodoUI = TodoUI;
});
