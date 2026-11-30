package com.warehouse.tariff.service;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import com.warehouse.tariff.dto.TariffRequest;
import com.warehouse.tariff.dto.TariffStatusRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TariffService {
    private final JdbcTemplate jdbc;
    public TariffService(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    @Transactional(readOnly=true)
    public PageResponse<Map<String,Object>> list(String type,String pack,String status,LocalDate effectiveOn,int page,int size) {
        checkPage(page,size); LocalDate on=effectiveOn==null?LocalDate.now():effectiveOn;
        Long total=jdbc.queryForObject("SELECT COUNT(*) FROM service_tariffs WHERE (? IS NULL OR service_type=?) AND (? IS NULL OR service_package=?) AND (? IS NULL OR status=?) AND (effective_from<=? AND (effective_to IS NULL OR effective_to>=?))",Long.class,type,type,pack,pack,status,status,on,on);
        List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM service_tariffs WHERE (? IS NULL OR service_type=?) AND (? IS NULL OR service_package=?) AND (? IS NULL OR status=?) AND (effective_from<=? AND (effective_to IS NULL OR effective_to>=?)) ORDER BY effective_from DESC,id DESC LIMIT ? OFFSET ?",type,type,pack,pack,status,status,on,on,size,page*size);
        int count=total==null?0:total.intValue(); return new PageResponse<>(rows,page,size,count,(int)Math.ceil((double)count/size));
    }
    @Transactional(readOnly=true) public Map<String,Object> get(Long id){return one(id);}
    @Transactional public Map<String,Object> create(TariffRequest r,String actorEmail){
        validDates(r); jdbc.update("INSERT INTO service_tariffs(code,name,service_type,service_package,unit,unit_price,effective_from,effective_to,status,created_by) VALUES(?,?,?,?,?,?,?,?, 'ACTIVE',(SELECT id FROM users WHERE LOWER(email)=LOWER(?)))",r.code().trim().toUpperCase(),r.name().trim(),r.serviceType().trim().toUpperCase(),blank(r.servicePackage()),r.unit().trim(),r.unitPrice(),r.effectiveFrom(),r.effectiveTo(),actorEmail);
        return get(jdbc.queryForObject("SELECT id FROM service_tariffs WHERE code=?",Long.class,r.code().trim().toUpperCase()));
    }
    @Transactional public Map<String,Object> update(Long id,TariffRequest r){
        one(id); validDates(r);
        Integer used=jdbc.queryForObject("SELECT COUNT(*) FROM invoice_items WHERE tariff_id=?",Integer.class,id);
        if(used!=null&&used>0) throw new BusinessException(HttpStatus.CONFLICT,"TARIFF_ALREADY_USED","Biểu phí đã được dùng; hãy tạo phiên bản giá mới để giữ nguyên hóa đơn cũ");
        jdbc.update("UPDATE service_tariffs SET code=?,name=?,service_type=?,service_package=?,unit=?,unit_price=?,effective_from=?,effective_to=? WHERE id=?",r.code().trim().toUpperCase(),r.name().trim(),r.serviceType().trim().toUpperCase(),blank(r.servicePackage()),r.unit().trim(),r.unitPrice(),r.effectiveFrom(),r.effectiveTo(),id);return get(id);
    }
    @Transactional public Map<String,Object> status(Long id,TariffStatusRequest r){one(id);jdbc.update("UPDATE service_tariffs SET status=? WHERE id=?",r.status(),id);return get(id);}
    private Map<String,Object> one(Long id){List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM service_tariffs WHERE id=?",id);if(rows.isEmpty())throw new BusinessException(HttpStatus.NOT_FOUND,"TARIFF_NOT_FOUND","Không tìm thấy biểu phí");return rows.get(0);}
    private void validDates(TariffRequest r){if(r.effectiveTo()!=null&&r.effectiveFrom().isAfter(r.effectiveTo()))throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_TARIFF_PERIOD","Ngày bắt đầu không được sau ngày kết thúc");}
    private void checkPage(int p,int s){if(p<0||s<1||s>100)throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_PAGE","page >= 0, size từ 1 đến 100");}
    private String blank(String s){return s==null||s.isBlank()?null:s.trim();}
}
