package cn.howxu.omniwms.operation.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ScanMapper {

    record Action(long taskId, String type, String actor, String barcode, String status) {
    }

    @Select("""
            SELECT task_id, action_type, actor, barcode, status
            FROM task_action WHERE operation_id = #{op}
            """)
    Action find(@Param("op") String op);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM task_action
            WHERE task_id = #{id} AND action_type = 'SCAN' AND status = 'PENDING')
            """)
    boolean hasPending(@Param("id") long id);

    @Insert("""
            INSERT INTO task_action(operation_id, task_id, action_type, actor, barcode)
                VALUES(#{op}, #{id}, 'SCAN', #{actor}, #{barcode})
            """)
    void insert(@Param("id") long id, @Param("op") String op,
            @Param("actor") String actor, @Param("barcode") String barcode);

    @Update("""
            UPDATE task_action a JOIN pick_task t ON t.id = a.task_id
                SET a.status = IF(#{ok}, 'CONFIRMED', 'REJECTED'), t.status = IF(#{ok}, 'DONE', 'PICKING')
                    WHERE t.id = #{id} AND t.status = 'PICKING'
                AND a.operation_id = #{op} AND a.action_type = 'SCAN' AND a.status = 'PENDING'
            """)
    void finish(@Param("id") long id, @Param("op") String op, @Param("ok") boolean ok);

}
