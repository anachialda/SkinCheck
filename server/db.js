// One shared pool of PostgreSQL connections for the whole server.
// Every route file uses it with: const db = require('../db');
require('dotenv').config();
const { Pool } = require('pg');

const connectionString = process.env.DATABASE_URL;
module.exports = new Pool(connectionString ? { connectionString } : {
  host: process.env.DB_HOST,
  port: Number(process.env.DB_PORT),
  database: process.env.DB_NAME,
  user: process.env.DB_USER,
  password: process.env.DB_PASSWORD,
});
