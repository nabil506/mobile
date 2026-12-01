const path = require('path');
require('dotenv').config({ path: path.resolve(__dirname, '../.env') });

const app = require('./app');
const { pool } = require('./config/db');

const PORT = Number(process.env.PORT || 3000);
const HOST = process.env.HOST || '0.0.0.0';

async function start() {
  try {
    await pool.query('SELECT 1');
    console.log(`MySQL connected (${process.env.DB_HOST || '127.0.0.1'}:${process.env.DB_PORT || 3306}/${process.env.DB_NAME || 'student_task_manager'})`);
  } catch (err) {
    console.warn(`Warning: MySQL belum terhubung saat startup (${err.message}). Pastikan service MySQL (XAMPP/Laragon) sudah berjalan.`);
  }

  app.listen(PORT, HOST, () => {
    console.log(`Student Task Manager Backend running at http://localhost:${PORT}`);
    console.log(`Android Emulator API Base URL: http://10.0.2.2:${PORT}/api`);
  });
}

start();
