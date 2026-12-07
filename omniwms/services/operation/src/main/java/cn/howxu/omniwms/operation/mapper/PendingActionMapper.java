package cn.howxu.omniwms.operation.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PendingActionMapper {

    record Pending(String op, long taskId, String type, String actor, String barcode) {
    }

    @Select("""
            SELECT operation_id, task_id, action_type, actor, barcode
            FROM task_action
            WHERE status = 'PENDING' AND operation_id > #{after}
            ORDER BY operation_id
            LIMIT 20
            """)
    List<Pending> after(@Param("after") String after);

}
