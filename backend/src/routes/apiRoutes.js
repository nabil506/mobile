const express = require('express');
const taskController = require('../controllers/taskController');
const metaController = require('../controllers/metaController');

const router = express.Router();

// Health & Bootstrap
router.get('/health', metaController.healthCheck);
router.get('/bootstrap', metaController.getBootstrapData);

// Courses
router.get('/courses', metaController.listCourses);
router.post('/courses', metaController.createCourse);

// Tasks (specific routes before :id)
router.get('/tasks', taskController.listTasks);
router.post('/tasks', taskController.createTask);
router.delete('/tasks/completed', taskController.clearCompletedTasks);
router.get('/tasks/:id', taskController.getTaskById);
router.put('/tasks/:id', taskController.updateTask);
router.patch('/tasks/:id/toggle', taskController.toggleTaskCompleted);
router.delete('/tasks/:id', taskController.deleteTask);

// SubTasks
router.post('/tasks/:id/subtasks', taskController.addSubTask);
router.patch('/tasks/:id/subtasks/:subTaskId/toggle', taskController.toggleSubTask);
router.delete('/tasks/:id/subtasks/:subTaskId', taskController.deleteSubTask);

// Student Profile & App Preferences
router.get('/profile', metaController.getProfile);
router.put('/profile', metaController.updateProfile);
router.get('/preferences', metaController.getPreferences);
router.put('/preferences', metaController.updatePreferences);

module.exports = router;
