# RAAHVO – MySQL Database Setup Guide
**Smart Travel Booking & Budget Trip Planning System**

---

## 1. Dual Persistence Architecture
1. **Live MySQL Database (JDBC Mode)**: Connects to MySQL (`RAAHVO_DB` on port `3306`) using `com.mysql.cj.jdbc.Driver` (`lib/mysql-connector-j-8.4.0.jar`). Uses `PreparedStatement`, batch passenger inserts, and ACID `commit()`/`rollback()`.
2. **Synchronized In-Memory Fallback Mode**: Automatically engages if MySQL is offline so evaluations and demonstrations never fail.

---

## 2. Quick Setup
1. Ensure MySQL Server 8.0+ is running on `localhost:3306`.
2. Run **`import_mysql.bat`** or import [`database/setup_mysql.sql`](file:///c:/Users/PC/Desktop/Raahvo/database/setup_mysql.sql) directly in MySQL:
   ```cmd
   mysql -u root -p -e "source database/setup_mysql.sql"
   ```
3. Verify connection credentials in [`config/db.properties`](file:///c:/Users/PC/Desktop/Raahvo/config/db.properties):
   ```properties
   db.mode=AUTO
   db.driver=com.mysql.cj.jdbc.Driver
   db.url=jdbc:mysql://localhost:3306/RAAHVO_DB?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
   db.user=root
   db.password=dikshA_B1612
   ```
4. Launch the application via `run.bat` and select **Option 8** to verify live database connectivity.
