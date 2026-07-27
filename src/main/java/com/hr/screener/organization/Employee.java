package com.hr.screener.organization;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * 员工主档。
 *
 * <p>phone/email 明文由应用层做信封加密后写入 phone/email 列；phone_hash/email_hash
 * 为标准化哈希，用于等值搜索。dingtalk_user_id 为本地存一份便于快速查询，外部映射
 * 仍然走 external_record_mapping（保留版本/哈希/tombstone 等同步元数据）。
 */
@Entity
@Table(name = "hr_employee")
public class Employee extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_no", length = 50)
    private String employeeNo;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 10)
    private String gender;

    @Column(length = 255)
    private String phone;

    @Column(name = "phone_hash", length = 64)
    private String phoneHash;

    @Column(length = 255)
    private String email;

    @Column(name = "email_hash", length = 64)
    private String emailHash;

    @Column(length = 500)
    private String avatar;

    /** ON_JOB / PROBATION / RESIGNED */
    @Column(name = "employment_status", length = 20)
    private String employmentStatus = "ON_JOB";

    @Column(name = "hired_at")
    private LocalDate hiredAt;

    @Column(name = "resigned_at")
    private LocalDate resignedAt;

    @Column(name = "dingtalk_user_id", length = 100)
    private String dingtalkUserId;

    @Column(name = "union_id", length = 100)
    private String unionId;

    @Column(name = "open_id", length = 100)
    private String openId;

    @Column(name = "job_number", length = 50)
    private String jobNumber;

    @Column(length = 100)
    private String title;

    @Column(name = "work_location", length = 200)
    private String workLocation;

    /** ACTIVE / DELETED，与 employment_status 区分：lifecycle 控制记录可见性，employment_status 描述在职状态 */
    @Column(name = "lifecycle_status", length = 20, nullable = false)
    private String lifecycleStatus = "ACTIVE";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String employeeNo) { this.employeeNo = employeeNo; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getPhoneHash() { return phoneHash; }
    public void setPhoneHash(String phoneHash) { this.phoneHash = phoneHash; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getEmailHash() { return emailHash; }
    public void setEmailHash(String emailHash) { this.emailHash = emailHash; }
    public String getAvatar() { return avatar; }
    public void setAvatar(String avatar) { this.avatar = avatar; }
    public String getEmploymentStatus() { return employmentStatus; }
    public void setEmploymentStatus(String employmentStatus) { this.employmentStatus = employmentStatus; }
    public LocalDate getHiredAt() { return hiredAt; }
    public void setHiredAt(LocalDate hiredAt) { this.hiredAt = hiredAt; }
    public LocalDate getResignedAt() { return resignedAt; }
    public void setResignedAt(LocalDate resignedAt) { this.resignedAt = resignedAt; }
    public String getDingtalkUserId() { return dingtalkUserId; }
    public void setDingtalkUserId(String dingtalkUserId) { this.dingtalkUserId = dingtalkUserId; }
    public String getUnionId() { return unionId; }
    public void setUnionId(String unionId) { this.unionId = unionId; }
    public String getOpenId() { return openId; }
    public void setOpenId(String openId) { this.openId = openId; }
    public String getJobNumber() { return jobNumber; }
    public void setJobNumber(String jobNumber) { this.jobNumber = jobNumber; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getWorkLocation() { return workLocation; }
    public void setWorkLocation(String workLocation) { this.workLocation = workLocation; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
}
