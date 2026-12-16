<?php

/**
 * Peta seluruh endpoint REST API Student Task Manager.
 * Semua route selain '/' dan '/health' mewajibkan header X-API-Key.
 */

require_once __DIR__ . '/../config/Helper.php';
require_once __DIR__ . '/../config/Database.php';
require_once __DIR__ . '/../core/Route.php';
require_once __DIR__ . '/../controllers/TaskController.php';
require_once __DIR__ . '/../controllers/MetaController.php';
require_once __DIR__ . '/../controllers/AuthController.php';
require_once __DIR__ . '/../controllers/RegisterController.php';
require_once __DIR__ . '/../controllers/NotificationController.php';

use app\core\Route;
use app\controllers\TaskController;
use app\controllers\MetaController;
use app\controllers\AuthController;
use app\controllers\RegisterController;
use app\controllers\NotificationController;

// Health & Bootstrap
Route::get('/', MetaController::class, 'healthCheck', false);
Route::get('/health', MetaController::class, 'healthCheck', false);
Route::get('/bootstrap', MetaController::class, 'getBootstrapData');

// Auth
Route::post('/auth/login', AuthController::class, 'login');
Route::post('/register.php', RegisterController::class, 'register');
Route::post('/auth/register', RegisterController::class, 'register');
Route::get('/auth/me', AuthController::class, 'me');
Route::post('/auth/logout', AuthController::class, 'logout');

// Courses
Route::get('/courses', MetaController::class, 'listCourses');
Route::post('/courses', MetaController::class, 'createCourse');

// Tasks (parameter id dikirim lewat query string ?id=...)
Route::get('/tasks', TaskController::class, 'listTasks');
Route::get('/tasks/detail', TaskController::class, 'getTaskById');
Route::post('/tasks', TaskController::class, 'createTask');
Route::put('/tasks', TaskController::class, 'updateTask');
Route::patch('/tasks', TaskController::class, 'patchTask');
Route::patch('/tasks/toggle', TaskController::class, 'toggleTaskCompleted');
Route::delete('/tasks', TaskController::class, 'deleteTask');
Route::delete('/tasks/completed', TaskController::class, 'clearCompletedTasks');

// SubTasks (parameter dikirim lewat ?id=... dan ?subTaskId=...)
Route::post('/tasks/subtasks', TaskController::class, 'addSubTask');
Route::patch('/tasks/subtasks/toggle', TaskController::class, 'toggleSubTask');
Route::delete('/tasks/subtasks', TaskController::class, 'deleteSubTask');

// Attachments (Unggah & Hapus Lampiran Foto Aman)
Route::post('/tasks/attachment', TaskController::class, 'uploadAttachment');
Route::get('/tasks/attachment/file', TaskController::class, 'serveAttachmentFile');
Route::delete('/tasks/attachment', TaskController::class, 'deleteAttachment');

// Notifications (Riwayat & Sinkronisasi Pengingat WorkManager)
Route::get('/notifications', NotificationController::class, 'listNotifications');
Route::post('/notifications', NotificationController::class, 'createNotification');
Route::patch('/notifications/read', NotificationController::class, 'markAsRead');

// Student Profile & App Preferences
Route::get('/profile', MetaController::class, 'getProfile');
Route::put('/profile', MetaController::class, 'updateProfile');
Route::post('/profile/avatar', MetaController::class, 'uploadAvatar');
Route::get('/profile/avatar/file', MetaController::class, 'serveAvatarFile');
Route::get('/preferences', MetaController::class, 'getPreferences');
Route::put('/preferences', MetaController::class, 'updatePreferences');

Route::run();
