package com.na;

import lombok.Data;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 *  * 代码生成器：
 *  * com.na.entity.XXXEntity
 *  * com.na.model.XXXModel
 *  * com.na.mapper.IXXXMapper
 *  * 使用Lombok @Data，自动生成Mapper基础CRUD
 * @author pg
 * @date 2026年06月22日
 */
public class MysqlCodeGenerator {
    // ===================== 数据库配置区（自行修改）=====================
    private static final String DB_URL = "jdbc:mysql://127.0.0.1:3306/xxx_app?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai";
    private static final String DB_USER = "na_dev";
    private static final String DB_PWD = "na";
    private static final String DRIVER_CLASS = "com.mysql.cj.jdbc.Driver";

    // 项目 src/main/java 绝对路径
    private static final String BASE_JAVA_PATH = "D:/workspace/xxx/src/main/java";

    // 全局根包前缀，统一抽取
    private static final String BASE_PACKAGE = "com.na";
    // =================================================================

    public static void main(String[] args) {
        // 不传参数 = 生成当前库所有表
        generateTable();
        // 多个表逗号分隔,指定表写法：
        // generateTable("sys_user,sys_user_token");
    }

    /**
     * 无参：生成数据库全部表代码
     */
    public static void generateTable() {
        List<String> allTables = getAllTables();
        if (allTables.isEmpty()) {
            System.out.println("当前数据库未查询到任何数据表");
            return;
        }
        String tableStr = String.join(",", allTables);
        generateTable(tableStr);
    }
    /**
     * 查询当前数据库所有表名
     */
    private static List<String> getAllTables() {
        List<String> tableList = new ArrayList<>();
        Connection conn = null;
        Statement stmt = null;
        ResultSet rs = null;
        try {
            Class.forName(DRIVER_CLASS);
            conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PWD);
            stmt = conn.createStatement();
            // 查询当前库所有表
            String sql = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() ORDER BY TABLE_NAME";
            rs = stmt.executeQuery(sql);
            while (rs.next()) {
                tableList.add(rs.getString("TABLE_NAME"));
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            close(rs, stmt, conn);
        }
        return tableList;
    }

    private static void close(ResultSet rs, Statement stmt, Connection conn) {
        try { if (rs != null) rs.close(); } catch (SQLException ignored) {}
        try { if (stmt != null) stmt.close(); } catch (SQLException ignored) {}
        try { if (conn != null) conn.close(); } catch (SQLException ignored) {}
    }

    /**
     * 批量生成多张表
     */
    public static void generateTable(String tableNames) {
        Connection conn = null;
        try {
            Class.forName(DRIVER_CLASS);
            conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PWD);
            String[] tables = tableNames.split(",");
            for (String table : tables) {
                table = table.trim();
                if (table.isEmpty()) continue;
                generateOneTable(conn, table);
                System.out.println("========== 表[" + table + "]全部代码生成完成 ==========\n");
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            closeConn(conn);
        }
    }

    /**
     * 单表生成 Entity + Model + Mapper
     */
    private static void generateOneTable(Connection conn, String tableName) throws SQLException, IOException {
        String tableComment = getTableComment(conn, tableName);
        List<ColumnInfo> columnList = getColumnList(conn, tableName);
        String camelCls = toUpperCamel(tableName);
        // 底层实体层
        generateEntity(camelCls, tableName, tableComment, columnList);
        generateModel(camelCls, tableComment, columnList);
        generateParams(camelCls, tableComment, columnList);
        generateMapper(camelCls, tableName, columnList);
        generateMapperXml(camelCls, tableName);
        generateRepo(camelCls, tableComment);
        generateRepoImpl(camelCls, tableComment);

        // Service层
        generateService(camelCls, tableComment);
        generateServiceImpl(camelCls, tableComment);

        // VO入参出参
        generateReqSaveVO(camelCls, columnList);
        generateReqUpdateVO(camelCls, columnList);
        generateReqPagingVO(camelCls, columnList);
        generateResPagingVO(camelCls, columnList);

        // Controller
        generateController(camelCls, tableName, tableComment);
    }

    /** 获取表注释 */
    private static String getTableComment(Connection conn, String tableName) throws SQLException {
        String sql = "SELECT TABLE_COMMENT FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?";
        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, tableName);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                String cmt = rs.getString("TABLE_COMMENT");
                // 兼容Java8，替代 isBlank()
                return cmt == null || cmt.trim().isEmpty() ? tableName : cmt;
            }
        }
        return tableName;
    }

    /** 获取字段信息列表 */
    private static List<ColumnInfo> getColumnList(Connection conn, String tableName) throws SQLException {
        List<ColumnInfo> list = new ArrayList<>();
        String sql = "SELECT COLUMN_NAME,DATA_TYPE,COLUMN_COMMENT,COLUMN_KEY FROM INFORMATION_SCHEMA.COLUMNS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION";
        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, tableName);
            ResultSet rs = pstmt.executeQuery();
            while (rs.next()) {
                ColumnInfo info = new ColumnInfo();
                info.columnName = rs.getString("COLUMN_NAME");
                info.dataType = rs.getString("DATA_TYPE");
                info.comment = rs.getString("COLUMN_COMMENT");
                info.isPrimary = "PRI".equals(rs.getString("COLUMN_KEY"));
                list.add(info);
            }
        }
        return list;
    }

    /** 生成 com.na.entity.XxxEntity 带@Data、MyBatis-Plus @TableId */
    private static void generateEntity(String clsName, String tableName, String tableComment, List<ColumnInfo> cols) throws IOException {
        String pkg = BASE_PACKAGE + ".entity";
        String fullCls = clsName + "Entity";
        StringBuilder sb = new StringBuilder();

        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import lombok.Data;\n");
//        sb.append("import org.apache.ibatis.annotations.Id;\n");
//        sb.append("import org.apache.ibatis.annotations.Table;\n");
//        sb.append("import org.apache.ibatis.annotations.Column;\n");
//        sb.append("import org.apache.ibatis.annotations.Table;\n");
//        sb.append("import org.apache.ibatis.annotations.Column;\n");
        sb.append("import com.baomidou.mybatisplus.annotation.*\n");
        sb.append("import java.time.LocalDateTime;\n");
        sb.append("import java.time.LocalDate;\n");
        // 特殊类型导入标记（适配 LocalDateTime / LocalDate / BigDecimal / 备用 util.Date）
        boolean needBigDecimal = false;
        boolean needLocalDateTime = false;
        boolean needLocalDate = false;
        boolean needUtilDate = false;

        for (ColumnInfo col : cols) {
            String jt = mysqlToJavaType(col.dataType);
            if (jt.contains("BigDecimal")) {
                needBigDecimal = true;
            }
            if (jt.contains("LocalDateTime")) {
                needLocalDateTime = true;
            }
            if (jt.contains("LocalDate")) {
                needLocalDate = true;
            }
            if (jt.contains("java.util.Date")) {
                needUtilDate = true;
            }
        }

        // 按需导入
        if (needBigDecimal) sb.append("import java.math.BigDecimal;\n");
        if (needLocalDateTime) sb.append("import java.time.LocalDateTime;\n");
        if (needLocalDate) sb.append("import java.time.LocalDate;\n");
        if (needUtilDate) sb.append("import java.util.Date;\n");
        sb.append("\n");

        sb.append("/**\n * ").append(tableComment).append("数据库实体\n */\n");
        sb.append("@Data\n");
        sb.append("@TableName(\"").append(tableName).append("\")\n");
        sb.append("public class ").append(fullCls).append(" {\n\n");

        for (ColumnInfo col : cols) {
            String field = toLowerCamel(col.columnName);
            String javaType = mysqlToJavaType(col.dataType);
            String cmt = col.comment == null ? "" : col.comment;

            sb.append("    /** ").append(cmt).append(" */\n");
//            if (col.isPrimary) {
//                sb.append("    @Id\n");
//            }
            if (col.isPrimary) {
                sb.append("    @TableId(type = IdType.ASSIGN_ID)\n");
            }
            // 自动填充注解判断
            String colNameLower = col.columnName.toLowerCase();
            if ("create_time".equals(colNameLower)) {
                sb.append("    @TableField(fill = FieldFill.INSERT)\n");
            } else if ("update_time".equals(colNameLower)) {
                sb.append("    @TableField(fill = FieldFill.INSERT_UPDATE)\n");
            }
//            sb.append("    @Column(\"").append(col.columnName).append("\")\n");
            sb.append("    private ").append(javaType).append(" ").append(field).append(";\n\n");
        }
        sb.append("}");

        writeFile(pkg, fullCls, sb.toString());
    }

    /** 生成 com.na.model.XxxModel @Data 纯POJO */
    private static void generateModel(String clsName, String tableComment, List<ColumnInfo> cols) throws IOException {
        String pkg = BASE_PACKAGE + ".model";
        String fullCls = clsName + "Model";
        StringBuilder sb = new StringBuilder();

        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import lombok.Data;\n");
        boolean needBigDecimal = false;
        boolean needLocalDateTime = false;
        boolean needLocalDate = false;
        boolean needUtilDate = false;

        for (ColumnInfo col : cols) {
            String jt = mysqlToJavaType(col.dataType);
            if (jt.contains("BigDecimal")) {
                needBigDecimal = true;
            }
            if (jt.contains("LocalDateTime")) {
                needLocalDateTime = true;
            }
            if (jt.contains("LocalDate")) {
                needLocalDate = true;
            }
            if (jt.contains("java.util.Date")) {
                needUtilDate = true;
            }
        }

        if (needBigDecimal) sb.append("import java.math.BigDecimal;\n");
        if (needLocalDateTime) sb.append("import java.time.LocalDateTime;\n");
        if (needLocalDate) sb.append("import java.time.LocalDate;\n");
        if (needUtilDate) sb.append("import java.util.Date;\n");
        sb.append("\n");

        sb.append("/**\n * ").append(tableComment).append("业务模型\n */\n");
        sb.append("@Data\n");
        sb.append("public class ").append(fullCls).append(" {\n\n");

        for (ColumnInfo col : cols) {
            String field = toLowerCamel(col.columnName);
            String javaType = mysqlToJavaType(col.dataType);
            String cmt = col.comment == null ? "" : col.comment;
            sb.append("    /** ").append(cmt).append(" */\n");
            sb.append("    private ").append(javaType).append(" ").append(field).append(";\n\n");
        }
        sb.append("}");

        writeFile(pkg, fullCls, sb.toString());
    }

    /** 生成 com.na.params.XxxParams @Data 纯POJO */
    private static void generateParams(String clsName, String tableComment, List<ColumnInfo> cols) throws IOException {
        String pkg = BASE_PACKAGE + ".params";
        String fullCls = clsName + "Params";
        StringBuilder sb = new StringBuilder();

        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import lombok.Data;\n");
        sb.append("import lombok.AllArgsConstructor;\n");
        sb.append("import lombok.NoArgsConstructor;\n");
        sb.append("import lombok.Builder;\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.base.NaBasePagesParam;\n");
        boolean needBigDecimal = false;
        boolean needLocalDateTime = false;
        boolean needLocalDate = false;
        boolean needUtilDate = false;

        for (ColumnInfo col : cols) {
            String jt = mysqlToJavaType(col.dataType);
            if (jt.contains("BigDecimal")) {
                needBigDecimal = true;
            }
            if (jt.contains("LocalDateTime")) {
                needLocalDateTime = true;
            }
            if (jt.contains("LocalDate")) {
                needLocalDate = true;
            }
            if (jt.contains("java.util.Date")) {
                needUtilDate = true;
            }
        }

        if (needBigDecimal) sb.append("import java.math.BigDecimal;\n");
        if (needLocalDateTime) sb.append("import java.time.LocalDateTime;\n");
        if (needLocalDate) sb.append("import java.time.LocalDate;\n");
        if (needUtilDate) sb.append("import java.util.Date;\n");
        sb.append("\n");

        sb.append("/**\n * ").append(tableComment).append("查询参数\n */\n");
        sb.append("@Data\n");
        sb.append("@AllArgsConstructor\n");
        sb.append("@NoArgsConstructor\n");
        sb.append("@Builder\n");
        // 继承父类 NaBasePagesParam
        sb.append("public class ").append(fullCls).append(" extends NaBasePagesParam {\n\n");

        for (ColumnInfo col : cols) {
            String field = toLowerCamel(col.columnName);
            String javaType = mysqlToJavaType(col.dataType);
            String cmt = col.comment == null ? "" : col.comment;
            sb.append("    /** ").append(cmt).append(" */\n");
            sb.append("    private ").append(javaType).append(" ").append(field).append(";\n\n");
        }
        sb.append("}");

        writeFile(pkg, fullCls, sb.toString());
    }

    /** 生成 com.na.mapper.XxxMapper 基础CRUD接口 */
    private static void generateMapper(String clsName, String tableName, List<ColumnInfo> cols) throws IOException {
        String pkg = BASE_PACKAGE + ".core.mapper";
        String mapperName = "I" + clsName + "Mapper";
        String entityFull = BASE_PACKAGE + ".entity." + clsName + "Entity";
        String paramsFull = BASE_PACKAGE + ".params." + clsName + "Params";
        String entityClass = clsName + "Entity";
        String paramsClass = clsName + "Params";

        // 找主键字段
        ColumnInfo pkCol = null;
        for (ColumnInfo c : cols) {
            if (c.isPrimary) {
                pkCol = c;
                break;
            }
        }
        String pkType = pkCol == null ? "Long" : mysqlToJavaType(pkCol.dataType);

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import ").append(entityFull).append(";\n");
        sb.append("import ").append(paramsFull).append(";\n");
        sb.append("import org.apache.ibatis.annotations.Param;\n");
        sb.append("import com.baomidou.mybatisplus.core.mapper.BaseMapper;\n");
        sb.append("import com.baomidou.mybatisplus.core.metadata.IPage;\n");
        sb.append("import com.baomidou.mybatisplus.extension.plugins.pagination.Page;\n");
        sb.append("import java.util.List;\n\n");

        sb.append("/**\n * ").append(tableName).append(" Mapper接口\n */\n");
        sb.append("public interface ").append(mapperName).append(" extends BaseMapper<").append(entityClass).append("> {\n\n");

        // 新增分页查询方法
        sb.append("    /** 分页条件查询 */\n");
        sb.append("    IPage<").append(entityClass).append("> queryPaging(Page<").append(entityClass).append("> page, @Param(\"params\") ").append(paramsClass).append(" params);\n\n");

        sb.append("}");

        writeFile(pkg, mapperName, sb.toString());
    }

    private static void generateRepo(String clsName, String tableComment) throws IOException {
        String pkg = BASE_PACKAGE + ".core.repo";
        String repoName = "I" + clsName + "Repo";

        String entityFull = BASE_PACKAGE + ".entity." + clsName + "Entity";
        String modelFull = BASE_PACKAGE + ".model." + clsName + "Model";
        String paramsFull = BASE_PACKAGE + ".params." + clsName + "Params";

        String entityShort = clsName + "Entity";
        String modelShort = clsName + "Model";
        String paramsShort = clsName + "Params";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");

        // 导包
        sb.append("import ").append(entityFull).append(";\n");
        sb.append("import ").append(modelFull).append(";\n");
        sb.append("import ").append(paramsFull).append(";\n");
        sb.append("import com.baomidou.mybatisplus.core.metadata.IPage;\n");
        sb.append("import com.baomidou.mybatisplus.extension.service.IService;\n\n");

        // 类注释 + 继承 IService
        sb.append("/**\n * ").append(tableComment).append(" Repo服务接口\n */\n");
        sb.append("public interface ").append(repoName).append(" extends IService<").append(entityShort).append("> {\n\n");

        // saveObj
        sb.append("    /** 新增对象 */\n");
        sb.append("    Boolean saveObj(").append(modelShort).append(" model);\n\n");

        // updateObj
        sb.append("    /** 修改对象 */\n");
        sb.append("    Boolean updateObj(").append(modelShort).append(" model);\n\n");

        // 分页查询
        sb.append("    /** 分页条件查询 */\n");
        sb.append("    IPage<").append(modelShort).append("> queryPaging(").append(paramsShort).append(" params);\n\n");

        sb.append("}");

        writeFile(pkg, repoName, sb.toString());
    }

    private static void generateRepoImpl(String clsName, String tableComment) throws IOException {
        // 实现类包路径
        String pkg = BASE_PACKAGE + ".core.repo.impl";
        String implName = clsName + "RepoImpl";

        // 各类全限定名
        String repoInterfaceFull = BASE_PACKAGE + ".core.repo.I" + clsName + "Repo";
        String mapperFull = BASE_PACKAGE + ".core.mapper.I" + clsName + "Mapper";
        String entityFull = BASE_PACKAGE + ".entity." + clsName + "Entity";
        String modelFull = BASE_PACKAGE + ".model." + clsName + "Model";
        String paramsFull = BASE_PACKAGE + ".params." + clsName + "Params";

        // 类简称
        String repoInterfaceShort = "I" + clsName + "Repo";
        String mapperShort = "I" + clsName + "Mapper";
        String entityShort = clsName + "Entity";
        String modelShort = clsName + "Model";
        String paramsShort = clsName + "Params";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");

        // 导包
        sb.append("import org.springframework.stereotype.Repository;\n");
        sb.append("import com.baomidou.mybatisplus.core.metadata.IPage;\n");
        sb.append("import com.baomidou.mybatisplus.extension.plugins.pagination.Page;\n");
        sb.append("import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.base.NaBasePagesDomain;\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.utils.NaObjConversionUtil;\n");
        sb.append("import ").append(repoInterfaceFull).append(";\n");
        sb.append("import ").append(mapperFull).append(";\n");
        sb.append("import ").append(entityFull).append(";\n");
        sb.append("import ").append(modelFull).append(";\n");
        sb.append("import ").append(paramsFull).append(";\n\n");

        // 类注释
        sb.append("/**\n * ").append(tableComment).append(" Repo实现类\n */\n");
        sb.append("@Repository\n");
        sb.append("public class ").append(implName).append(" extends ServiceImpl<").append(mapperShort).append(", ").append(entityShort).append("> implements ").append(repoInterfaceShort).append(" {\n\n");

        // saveObj 重写
        sb.append("    @Override\n");
        sb.append("    public Boolean saveObj(").append(modelShort).append(" model) {\n");
        sb.append("        return super.save(NaObjConversionUtil.copyProperties(model, ").append(entityShort).append(".class));\n");
        sb.append("    }\n\n");

        // updateObj 重写
        sb.append("    @Override\n");
        sb.append("    public Boolean updateObj(").append(modelShort).append(" model) {\n");
        sb.append("        return super.updateById(NaObjConversionUtil.copyProperties(model, ").append(entityShort).append(".class));\n");
        sb.append("    }\n\n");

        // 分页查询重写
        sb.append("    @Override\n");
        sb.append("    public IPage<").append(modelShort).append("> queryPaging(").append(paramsShort).append(" params) {\n");
        sb.append("        Page<").append(entityShort).append("> page = new Page<>(params.getCurrentPage(), params.getPageSize());\n");
        sb.append("        IPage<").append(entityShort).append("> iPage = baseMapper.queryPaging(page, params);\n");
        sb.append("        return NaBasePagesDomain.iPages(iPage, NaObjConversionUtil.copyPropertiesList(iPage.getRecords(), ").append(modelShort).append(".class));\n");
        sb.append("    }\n\n");

        sb.append("}");

        writeFile(pkg, implName, sb.toString());
    }

    private static void generateService(String clsName, String tableComment) throws IOException {
        String pkg = BASE_PACKAGE + ".core.service";
        String serviceName = "I" + clsName + "Service";

        String saveVoFull = BASE_PACKAGE + ".controller.vo.req." + clsName.toLowerCase() + ".Req" + clsName + "SaveVO";
        String updateVoFull = BASE_PACKAGE + ".controller.vo.req." + clsName.toLowerCase() + ".Req" + clsName + "UpdateVO";
        String pagingVoFull = BASE_PACKAGE + ".controller.vo.req." + clsName.toLowerCase() + ".Req" + clsName + "PagingVO";

        String saveVoShort = "Req" + clsName + "SaveVO";
        String updateVoShort = "Req" + clsName + "UpdateVO";
        String pagingVoShort = "Req" + clsName + "PagingVO";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.result.R;\n");
        sb.append("import ").append(saveVoFull).append(";\n");
        sb.append("import ").append(updateVoFull).append(";\n");
        sb.append("import ").append(pagingVoFull).append(";\n\n");

        sb.append("/**\n * ").append(tableComment).append(" Service接口\n */\n");
        sb.append("public interface ").append(serviceName).append(" {\n\n");

        sb.append("    R saveObj(").append(saveVoShort).append(" vo);\n\n");
        sb.append("    R updateObj(").append(updateVoShort).append(" vo);\n\n");
        sb.append("    R queryPaging(").append(pagingVoShort).append(" pagingVO);\n\n");

        sb.append("}");

        writeFile(pkg, serviceName, sb.toString());
    }

    private static void generateServiceImpl(String clsName, String tableComment) throws IOException {
        String pkg = BASE_PACKAGE + ".core.service.impl";
        String implName = clsName + "ServiceImpl";

        String serviceInterfaceFull = BASE_PACKAGE + ".core.service.I" + clsName + "Service";
        String repoFull = BASE_PACKAGE + ".core.repo.I" + clsName + "Repo";
        String modelFull = BASE_PACKAGE + ".model." + clsName + "Model";
        String paramsFull = BASE_PACKAGE + ".params." + clsName + "Params";
        String saveVoFull = BASE_PACKAGE + ".controller.vo.req." + clsName.toLowerCase() + ".Req" + clsName + "SaveVO";
        String updateVoFull = BASE_PACKAGE + ".controller.vo.req." + clsName.toLowerCase() + ".Req" + clsName + "UpdateVO";
        String pagingVoFull = BASE_PACKAGE + ".controller.vo.req." + clsName.toLowerCase() + ".Req" + clsName + "PagingVO";
        String resPagingVoFull = BASE_PACKAGE + ".controller.vo.res." + clsName.toLowerCase() + ".Res" + clsName + "PagingVO";

        String serviceShort = "I" + clsName + "Service";
        String repoShort = "I" + clsName + "Repo";
        String modelShort = clsName + "Model";
        String paramsShort = clsName + "Params";
        String saveVoShort = "Req" + clsName + "SaveVO";
        String updateVoShort = "Req" + clsName + "UpdateVO";
        String pagingVoShort = "Req" + clsName + "PagingVO";
        String resPagingVoShort = "Res" + clsName + "PagingVO";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.result.R;\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.base.NaBasePagesDomain;\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.utils.NaObjConversionUtil;\n");
        sb.append("import com.baomidou.mybatisplus.core.metadata.IPage;\n");
        sb.append("import lombok.RequiredArgsConstructor;\n");
        sb.append("import lombok.extern.slf4j.Slf4j;\n");
        sb.append("import org.springframework.stereotype.Service;\n");
        sb.append("import org.springframework.transaction.annotation.Transactional;\n");
        sb.append("import ").append(serviceInterfaceFull).append(";\n");
        sb.append("import ").append(repoFull).append(";\n");
        sb.append("import ").append(modelFull).append(";\n");
        sb.append("import ").append(paramsFull).append(";\n");
        sb.append("import ").append(saveVoFull).append(";\n");
        sb.append("import ").append(updateVoFull).append(";\n");
        sb.append("import ").append(pagingVoFull).append(";\n");
        sb.append("import ").append(resPagingVoFull).append(";\n\n");

        sb.append("/**\n * ").append(tableComment).append(" Service实现\n */\n");
        sb.append("@Service\n");
        sb.append("@Slf4j\n");
        sb.append("@RequiredArgsConstructor\n");
        sb.append("public class ").append(implName).append(" implements ").append(serviceShort).append(" {\n\n");

        sb.append("    private final ").append(repoShort).append(" ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Repo;\n\n");

        // saveObj
        sb.append("    @Override\n");
        sb.append("    @Transactional(rollbackFor = Exception.class)\n");
        sb.append("    public R saveObj(").append(saveVoShort).append(" vo) {\n");
        sb.append("        ").append(modelShort).append(" ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Model = ").append(modelShort).append(".builder()\n");
        sb.append("                .build();\n");
        sb.append("        ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Repo.saveObj(").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Model);\n");
        sb.append("        return R.successNotMsg();\n");
        sb.append("    }\n\n");

        // updateObj
        sb.append("    @Override\n");
        sb.append("    @Transactional(rollbackFor = Exception.class)\n");
        sb.append("    public R updateObj(").append(updateVoShort).append(" vo) {\n");
        sb.append("        ").append(modelShort).append(" ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Model = ").append(modelShort).append(".builder()\n");
        sb.append("                .id(vo.getId())\n");
        sb.append("                .build();\n");
        sb.append("        ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Repo.updateObj(").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Model);\n");
        sb.append("        return R.successNotMsg();\n");
        sb.append("    }\n\n");

        // queryPaging
        sb.append("    @Override\n");
        sb.append("    public R queryPaging(").append(pagingVoShort).append(" pagingVO) {\n");
        sb.append("        ").append(paramsShort).append(" params = ").append(paramsShort).append(".builder()\n");
        sb.append("                .build();\n");
        sb.append("        params.setCurrentPage(pagingVO.getCurrentPage());\n");
        sb.append("        params.setPageSize(pagingVO.getPageSize());\n");
        sb.append("        IPage<").append(modelShort).append("> ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("ModelIPage = ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Repo.queryPaging(params);\n");
        sb.append("        return R.successNotMsg(NaBasePagesDomain.pages(").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("ModelIPage, NaObjConversionUtil.copyPropertiesList(").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("ModelIPage.getRecords(), ").append(resPagingVoShort).append(".class)));\n");
        sb.append("    }\n\n");

        sb.append("}");

        writeFile(pkg, implName, sb.toString());
    }

    private static void generateController(String clsName, String tableName, String tableComment) throws IOException {
        String pkg = BASE_PACKAGE + ".controller";
        String ctrlName = clsName + "Controller";
        String lowerCls = clsName.toLowerCase();

        String serviceFull = BASE_PACKAGE + ".core.service.I" + clsName + "Service";
        String saveVoFull = BASE_PACKAGE + ".controller.vo.req." + lowerCls + ".Req" + clsName + "SaveVO";
        String updateVoFull = BASE_PACKAGE + ".controller.vo.req." + lowerCls + ".Req" + clsName + "UpdateVO";
        String pagingVoFull = BASE_PACKAGE + ".controller.vo.req." + lowerCls + ".Req" + clsName + "PagingVO";

        String serviceShort = "I" + clsName + "Service";
        String saveVoShort = "Req" + clsName + "SaveVO";
        String updateVoShort = "Req" + clsName + "UpdateVO";
        String pagingVoShort = "Req" + clsName + "PagingVO";
        String pathUrl = "/api/" + lowerCls;

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.result.R;\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.base.NaBaseController;\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.result.enums.NaStatus;\n");
        sb.append("import io.swagger.annotations.Api;\n");
        sb.append("import io.swagger.annotations.ApiOperation;\n");
        sb.append("import lombok.RequiredArgsConstructor;\n");
        sb.append("import org.springframework.validation.annotation.Validated;\n");
        sb.append("import org.springframework.web.bind.annotation.*;\n");
        sb.append("import ").append(serviceFull).append(";\n");
        sb.append("import ").append(saveVoFull).append(";\n");
        sb.append("import ").append(updateVoFull).append(";\n");
        sb.append("import ").append(pagingVoFull).append(";\n\n");

        sb.append("@Api(tags = \"").append(tableComment).append("模块\")\n");
        sb.append("@RestController\n");
        sb.append("@RequestMapping(\"").append(pathUrl).append("\")\n");
        sb.append("@RequiredArgsConstructor\n");
        sb.append("public class ").append(ctrlName).append(" extends NaBaseController {\n\n");

        sb.append("    private final ").append(serviceShort).append(" ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Service;\n\n");

        // 新增
        sb.append("    @ApiOperation(\"创建").append(tableComment).append("\")\n");
        sb.append("    @PostMapping(\"/save\")\n");
        sb.append("    public R save(@RequestBody @Validated ").append(saveVoShort).append(" vo){\n");
        sb.append("        return ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Service.saveObj(vo);\n");
        sb.append("    }\n\n");

        // 修改
        sb.append("    @ApiOperation(\"编辑").append(tableComment).append("\")\n");
        sb.append("    @PutMapping(\"/update\")\n");
        sb.append("    public R update(@RequestBody @Validated ").append(updateVoShort).append(" vo){\n");
        sb.append("        return ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Service.updateObj(vo);\n");
        sb.append("    }\n\n");

        // 分页列表
        sb.append("    @ApiOperation(\"列表分页查询\")\n");
        sb.append("    @PostMapping(\"/list-paging\")\n");
        sb.append("    public R queryPaging(@RequestBody ").append(pagingVoShort).append(" pagingVO){\n");
        sb.append("        if(NaStatus.SUCCESS != checkPageParams(pagingVO.getCurrentPage(), pagingVO.getPageSize())){\n");
        sb.append("            return R.error(NaStatus.ERROR);\n");
        sb.append("        }\n");
        sb.append("        return ").append(Character.toLowerCase(clsName.charAt(0))).append(clsName.substring(1)).append("Service.queryPaging(pagingVO);\n");
        sb.append("    }\n\n");

        sb.append("}");

        writeFile(pkg, ctrlName, sb.toString());
    }

    private static void generateReqSaveVO(String clsName, List<ColumnInfo> cols) throws IOException {
        String lowerCls = clsName.toLowerCase();
        String pkg = BASE_PACKAGE + ".controller.vo.req." + lowerCls;
        String voName = "Req" + clsName + "SaveVO";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import io.swagger.annotations.ApiModel;\n");
        sb.append("import io.swagger.annotations.ApiModelProperty;\n");
        sb.append("import lombok.Data;\n");
        sb.append("import javax.validation.constraints.NotNull;\n");
        boolean needBigDecimal = false, needLocalDateTime = false, needLocalDate = false, needUtilDate = false;
        for (ColumnInfo col : cols) {
            String jt = mysqlToJavaType(col.dataType);
            if (jt.contains("BigDecimal")) needBigDecimal = true;
            if (jt.contains("LocalDateTime")) needLocalDateTime = true;
            if (jt.contains("LocalDate")) needLocalDate = true;
            if (jt.contains("java.util.Date")) needUtilDate = true;
        }
        if (needBigDecimal) sb.append("import java.math.BigDecimal;\n");
        if (needLocalDateTime) sb.append("import java.time.LocalDateTime;\n");
        if (needLocalDate) sb.append("import java.time.LocalDate;\n");
        if (needUtilDate) sb.append("import java.util.Date;\n");
        sb.append("\n");

        sb.append("@ApiModel(description = \"").append(clsName).append("新增入参\")\n");
        sb.append("@Data\n");
        sb.append("public class ").append(voName).append(" {\n\n");

        for (ColumnInfo col : cols) {
            String field = toLowerCamel(col.columnName);
            String javaType = mysqlToJavaType(col.dataType);
            String cmt = col.comment == null ? "" : col.comment;
            sb.append("    /** ").append(cmt).append(" */\n");
            if (col.isPrimary) {
                sb.append("    @NotNull(message = \"ID不能为空\")\n");
            }
            sb.append("    @ApiModelProperty(value = \"").append(cmt).append("\")\n");
            sb.append("    private ").append(javaType).append(" ").append(field).append(";\n\n");
        }
        sb.append("}");
        writeFile(pkg, voName, sb.toString());
    }

    private static void generateReqUpdateVO(String clsName, List<ColumnInfo> cols) throws IOException {
        String lowerCls = clsName.toLowerCase();
        String pkg = BASE_PACKAGE + ".controller.vo.req." + lowerCls;
        String voName = "Req" + clsName + "UpdateVO";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import io.swagger.annotations.ApiModel;\n");
        sb.append("import io.swagger.annotations.ApiModelProperty;\n");
        sb.append("import lombok.Data;\n");
        sb.append("import javax.validation.constraints.NotNull;\n");
        boolean needBigDecimal = false, needLocalDateTime = false, needLocalDate = false, needUtilDate = false;
        for (ColumnInfo col : cols) {
            String jt = mysqlToJavaType(col.dataType);
            if (jt.contains("BigDecimal")) needBigDecimal = true;
            if (jt.contains("LocalDateTime")) needLocalDateTime = true;
            if (jt.contains("LocalDate")) needLocalDate = true;
            if (jt.contains("java.util.Date")) needUtilDate = true;
        }
        if (needBigDecimal) sb.append("import java.math.BigDecimal;\n");
        if (needLocalDateTime) sb.append("import java.time.LocalDateTime;\n");
        if (needLocalDate) sb.append("import java.time.LocalDate;\n");
        if (needUtilDate) sb.append("import java.util.Date;\n");
        sb.append("\n");

        sb.append("@ApiModel(description = \"").append(clsName).append("修改入参\")\n");
        sb.append("@Data\n");
        sb.append("public class ").append(voName).append(" {\n\n");

        for (ColumnInfo col : cols) {
            String field = toLowerCamel(col.columnName);
            String javaType = mysqlToJavaType(col.dataType);
            String cmt = col.comment == null ? "" : col.comment;
            sb.append("    /** ").append(cmt).append(" */\n");
            if (col.isPrimary) {
                sb.append("    @NotNull(message = \"ID不能为空\")\n");
            }
            sb.append("    @ApiModelProperty(value = \"").append(cmt).append("\")\n");
            sb.append("    private ").append(javaType).append(" ").append(field).append(";\n\n");
        }
        sb.append("}");
        writeFile(pkg, voName, sb.toString());
    }

    private static void generateReqPagingVO(String clsName, List<ColumnInfo> cols) throws IOException {
        String lowerCls = clsName.toLowerCase();
        String pkg = BASE_PACKAGE + ".controller.vo.req." + lowerCls;
        String voName = "Req" + clsName + "PagingVO";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.base.NaBasePagesParam;\n");
        sb.append("import io.swagger.annotations.ApiModel;\n");
        sb.append("import io.swagger.annotations.ApiModelProperty;\n");
        sb.append("import lombok.Data;\n");
        boolean needBigDecimal = false, needLocalDateTime = false, needLocalDate = false, needUtilDate = false;
        for (ColumnInfo col : cols) {
            String jt = mysqlToJavaType(col.dataType);
            if (jt.contains("BigDecimal")) needBigDecimal = true;
            if (jt.contains("LocalDateTime")) needLocalDateTime = true;
            if (jt.contains("LocalDate")) needLocalDate = true;
            if (jt.contains("java.util.Date")) needUtilDate = true;
        }
        if (needBigDecimal) sb.append("import java.math.BigDecimal;\n");
        if (needLocalDateTime) sb.append("import java.time.LocalDateTime;\n");
        if (needLocalDate) sb.append("import java.time.LocalDate;\n");
        if (needUtilDate) sb.append("import java.util.Date;\n");
        sb.append("\n");

        sb.append("@ApiModel(description = \"").append(clsName).append("分页查询入参\")\n");
        sb.append("@Data\n");
        sb.append("public class ").append(voName).append(" extends NaBasePagesParam {\n\n");

        for (ColumnInfo col : cols) {
            String field = toLowerCamel(col.columnName);
            String javaType = mysqlToJavaType(col.dataType);
            String cmt = col.comment == null ? "" : col.comment;
            sb.append("    /** ").append(cmt).append(" */\n");
            sb.append("    @ApiModelProperty(value = \"").append(cmt).append("\")\n");
            sb.append("    private ").append(javaType).append(" ").append(field).append(";\n\n");
        }
        sb.append("}");
        writeFile(pkg, voName, sb.toString());
    }

    private static void generateResPagingVO(String clsName, List<ColumnInfo> cols) throws IOException {
        String lowerCls = clsName.toLowerCase();
        String pkg = BASE_PACKAGE + ".controller.vo.res." + lowerCls;
        String voName = "Res" + clsName + "PagingVO";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import ").append(BASE_PACKAGE).append(".common.base.NaBasePagesParam;\n");
        sb.append("import io.swagger.annotations.ApiModel;\n");
        sb.append("import io.swagger.annotations.ApiModelProperty;\n");
        sb.append("import lombok.AllArgsConstructor;\n");
        sb.append("import lombok.Builder;\n");
        sb.append("import lombok.Data;\n");
        sb.append("import lombok.NoArgsConstructor;\n");
        boolean needBigDecimal = false, needLocalDateTime = false, needLocalDate = false, needUtilDate = false;
        for (ColumnInfo col : cols) {
            String jt = mysqlToJavaType(col.dataType);
            if (jt.contains("BigDecimal")) needBigDecimal = true;
            if (jt.contains("LocalDateTime")) needLocalDateTime = true;
            if (jt.contains("LocalDate")) needLocalDate = true;
            if (jt.contains("java.util.Date")) needUtilDate = true;
        }
        if (needBigDecimal) sb.append("import java.math.BigDecimal;\n");
        if (needLocalDateTime) sb.append("import java.time.LocalDateTime;\n");
        if (needLocalDate) sb.append("import java.time.LocalDate;\n");
        if (needUtilDate) sb.append("import java.util.Date;\n");
        sb.append("\n");

        sb.append("@ApiModel(description = \"").append(clsName).append("分页出参\")\n");
        sb.append("@Data\n");
        sb.append("@Builder\n");
        sb.append("@NoArgsConstructor\n");
        sb.append("@AllArgsConstructor\n");
        sb.append("public class ").append(voName).append(" extends NaBasePagesParam {\n\n");

        for (ColumnInfo col : cols) {
            String field = toLowerCamel(col.columnName);
            String javaType = mysqlToJavaType(col.dataType);
            String cmt = col.comment == null ? "" : col.comment;
            sb.append("    /** ").append(cmt).append(" */\n");
            sb.append("    @ApiModelProperty(value = \"").append(cmt).append("\")\n");
            sb.append("    private ").append(javaType).append(" ").append(field).append(";\n\n");
        }
        sb.append("}");
        writeFile(pkg, voName, sb.toString());
    }


    /**
     * 生成 MyBatis Mapper XML 文件
     */
    private static void generateMapperXml(String clsName, String tableName) throws IOException {
        String mapperPackage = BASE_PACKAGE + ".mapper";
        String mapperInterfaceName = "I" + clsName + "Mapper";
        String xmlFileName = mapperInterfaceName + ".xml";

        // 你自己修改 XML 存放路径，一般是 resources/mapper
        // 示例：项目resources/mapper目录绝对路径
        String xmlBasePath = "D:/workspace/xxx/src/main/resources/mapper";

        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n\n");
        sb.append("<!DOCTYPE mapper PUBLIC \"-//mybatis.org//DTD Mapper 3.0//EN\" \"http://mybatis.org/dtd/mybatis-3-mapper.dtd\" >\n");
        sb.append("<mapper namespace=\"").append(mapperPackage).append(".").append(mapperInterfaceName).append("\">\n\n");

        sb.append("    <select id=\"queryPaging\" resultType=\"").append(BASE_PACKAGE).append(".entity.").append(clsName).append("Entity\">\n");
        sb.append("        SELECT * FROM ").append(tableName).append("\n");
        sb.append("        <where>\n");
        sb.append("            <!-- 自行拼接查询条件 -->\n");
        sb.append("        </where>\n");
        sb.append("    </select>\n\n");

        sb.append("</mapper>");

        // 创建目录并写入文件
        File dir = new File(xmlBasePath);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File xmlFile = new File(dir, xmlFileName);
        try (FileWriter fw = new FileWriter(xmlFile)) {
            fw.write(sb.toString());
        }
        System.out.println("已生成MapperXML：" + xmlFile.getAbsolutePath());
    }

    /** 文件写入工具 */
    private static void writeFile(String packageName, String className, String content) throws IOException {
        String pkgPath = packageName.replace(".", "/");
        File dir = new File(BASE_JAVA_PATH + "/" + pkgPath);
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, className + ".java");
        try (FileWriter fw = new FileWriter(file)) {
            fw.write(content);
        }
        System.out.println("已生成：" + file.getAbsolutePath());
    }

    /** MySQL类型转Java类型 */
    private static String mysqlToJavaType(String mysqlType) {
        if (mysqlType == null) return "String";
        mysqlType = mysqlType.toLowerCase().trim();

        if ("tinyint".equals(mysqlType)) return "Integer";
        if ("smallint".equals(mysqlType)) return "Integer";
        if ("int".equals(mysqlType)) return "Integer";
        if ("bigint".equals(mysqlType)) return "Long";
        if ("float".equals(mysqlType)) return "Float";
        if ("double".equals(mysqlType)) return "Double";
        if (mysqlType.contains("decimal")) return "java.math.BigDecimal";
//        if (mysqlType.contains("datetime") || mysqlType.contains("timestamp")) return "java.util.Date";
        if ("datetime".equals(mysqlType) || "timestamp".equals(mysqlType)) return "LocalDateTime";
        if ("date".equals(mysqlType)) return "LocalDate";

        return "String";
    }

    /** 下划线转小驼峰 user_name -> userName */
    private static String toLowerCamel(String str) {
        if (str == null || !str.contains("_")) return str;
        StringBuilder sb = new StringBuilder();
        boolean nextUp = false;
        for (char c : str.toCharArray()) {
            if (c == '_') {
                nextUp = true;
            } else {
                if (nextUp) {
                    sb.append(Character.toUpperCase(c));
                    nextUp = false;
                } else {
                    sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    /** 下划线转大驼峰 user_name -> UserName */
    private static String toUpperCamel(String str) {
        String lower = toLowerCamel(str);
        if (lower.isEmpty()) return lower;
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static void closeConn(Connection conn) {
        try {
            if (conn != null) conn.close();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /** 字段信息实体 */
    @Data
    static class ColumnInfo {
        String columnName;
        String dataType;
        String comment;
        boolean isPrimary;
    }
}
