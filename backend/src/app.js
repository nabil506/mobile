const express = require('express');
const cors = require('cors');
const apiRoutes = require('./routes/apiRoutes');

const app = express();

app.use(cors());
app.use(express.json({ limit: '2mb' }));

// Request logger
app.use((req, res, next) => {
  const start = Date.now();
  res.on('finish', () => {
    const duration = Date.now() - start;
    console.log(`[${new Date().toISOString()}] ${req.method} ${req.originalUrl} -> ${res.statusCode} (${duration}ms)`);
  });
  next();
});

app.get('/', (req, res) => {
  res.json({
    service: 'Student Task Manager REST API',
    version: '1.0.0',
    endpoints: {
      health: 'GET /api/health',
      bootstrap: 'GET /api/bootstrap',
      tasks: 'GET/POST /api/tasks',
      taskDetail: 'GET/PUT/DELETE /api/tasks/:id',
      toggleTask: 'PATCH /api/tasks/:id/toggle',
      clearCompleted: 'DELETE /api/tasks/completed',
      subTasks: 'POST /api/tasks/:id/subtasks',
      toggleSubTask: 'PATCH /api/tasks/:id/subtasks/:subTaskId/toggle',
      courses: 'GET/POST /api/courses',
      profile: 'GET/PUT /api/profile',
      preferences: 'GET/PUT /api/preferences',
    },
  });
});

app.use('/api', apiRoutes);

// 404 handler
app.use((req, res) => {
  res.status(404).json({
    success: false,
    message: `Endpoint ${req.method} ${req.originalUrl} tidak ditemukan`,
  });
});

// Global error handler
app.use((err, req, res, _next) => {
  console.error('API Error:', err);
  res.status(err.status || 500).json({
    success: false,
    message: err.message || 'Terjadi kesalahan pada server',
  });
});

module.exports = app;
