package org.egov.filestore.persistence.repository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.egov.common.contract.request.RequestInfo;
import org.egov.filestore.domain.model.FileInfo;
import org.egov.filestore.domain.model.FileLocation;
import org.egov.filestore.domain.model.Resource;
import org.egov.filestore.persistence.entity.Artifact;
import org.egov.filestore.repository.CloudFilesManager;
import org.egov.filestore.repository.impl.minio.MinioRepository;
import org.egov.filestore.config.FileStoreConfig;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class ArtifactRepository {

	private FileStoreJpaRepository fileStoreJpaRepository;
	
	@Autowired
	private CloudFilesManager cloudFilesManager;

	@Autowired
	private FileStoreConfig fileStoreConfig;

	@Value("${isAzureStorageEnabled}")
	private Boolean isAzureStorageEnabled;

	@Value("${source.azure.blob}")
	private String azureBlobSource;

	

	public ArtifactRepository(FileStoreJpaRepository fileStoreJpaRepository) {

		this.fileStoreJpaRepository = fileStoreJpaRepository;
	}

	public List<String> save(List<org.egov.filestore.domain.model.Artifact> artifacts, RequestInfo requestInfo) {
		cloudFilesManager.saveFiles(artifacts);
		List<Artifact> artifactEntities = new ArrayList<>();
		artifacts.forEach(artifact -> {
			artifactEntities.add(mapToEntity(artifact, requestInfo));
		});
		return fileStoreJpaRepository.saveAll(artifactEntities).stream().map(Artifact::getFileStoreId)
				.collect(Collectors.toList());
	}

	/**
	 * Converts POJO artifact to JPA Entity artifact
	 * 
	 * @param artifact
	 * @return
	 */
	private Artifact mapToEntity(org.egov.filestore.domain.model.Artifact artifact, RequestInfo requestInfo) {

		FileLocation fileLocation = artifact.getFileLocation();
		Artifact entityArtifact = Artifact.builder().fileStoreId(fileLocation.getFileStoreId())
				.fileName(fileLocation.getFileName()).contentType(artifact.getMultipartFile().getContentType())
				.module(fileLocation.getModule()).tag(fileLocation.getTag()).tenantId(fileLocation.getTenantId())
				.fileSource(fileLocation.getFileSource())
				//.createdBy(requestInfo.getUserInfo().getUuid())
				//.lastModifiedBy(requestInfo.getUserInfo().getUuid())
				//.createdTime(System.currentTimeMillis())
				//.lastModifiedTime(System.currentTimeMillis())
				.build();
		if (isAzureStorageEnabled)
			entityArtifact.setFileSource(azureBlobSource);
	

		return entityArtifact;
	}

	/*
	 * private List<Artifact>
	 * mapArtifactsListToEntitiesList(List<org.egov.filestore.domain.model.
	 * Artifact> artifacts) { return artifacts.stream() .map(this::mapToEntity)
	 * .collect(Collectors.toList()); }
	 * 
	 * private Artifact mapToEntity(org.egov.filestore.domain.model.Artifact
	 * artifact) {
	 * 
	 * FileLocation fileLocation = artifact.getFileLocation(); return
	 * Artifact.builder().fileStoreId(fileLocation.getFileStoreId()).fileName(
	 * fileLocation.getFileName())
	 * .contentType(artifact.getMultipartFile().getContentType()).module(
	 * fileLocation.getModule())
	 * .tag(fileLocation.getTag()).tenantId(fileLocation.getTenantId()).build();
	 * }
	 */
/**
 * 
 * @param fileStoreId
 * @param tenantId
 * @return
 * @throws IOException
 * This api needs to be enhanced to pick right object .All repositories should implement cloudmanager and it should provide 
 * simple get api too
 */
	public Resource find(String fileStoreId, String tenantId) throws IOException {
		Artifact artifact = fileStoreJpaRepository.findByFileStoreIdAndTenantId(fileStoreId, tenantId);
		if (artifact == null)
			throw new CustomException("NOT_FOUND", "Invalid filestoreid or tenantid");

		org.springframework.core.io.Resource resource = null;
	
		if (artifact.getFileLocation().getFileSource().equals("minio")) {
		// if only DiskFileStoreRepository use read else ignore
		MinioRepository repo = (MinioRepository) cloudFilesManager;
		resource = repo.read(artifact.getFileLocation());
	}
		 
      if(null!=resource)
		return new Resource(artifact.getContentType(), artifact.getFileName(), resource, artifact.getTenantId(),
				"" + resource.getFile().length() + " bytes");
      else
    	  return null;
	}

	public List<FileInfo> findByTag(String tag, String tenantId) {
		return fileStoreJpaRepository.findByTagAndTenantId(tag, tenantId).stream().map(this::mapArtifactToFileInfo)
				.collect(Collectors.toList());
	}

	private FileInfo mapArtifactToFileInfo(Artifact artifact) {
		FileLocation fileLocation = new FileLocation(artifact.getFileStoreId(), artifact.getModule(), artifact.getTag(),
				artifact.getTenantId(), artifact.getFileName(), artifact.getFileSource());

		return new FileInfo(artifact.getContentType(), fileLocation, artifact.getTenantId());
	}

	public List<Artifact> getByTenantIdAndFileStoreIdList(String tenantId, List<String> fileStoreIds) {
		return fileStoreJpaRepository.findByTenantIdAndFileStoreIdList(tenantId, fileStoreIds);
	}

	public void delete(List<String> fileStoreIds, String tenantId) {
		if (CollectionUtils.isEmpty(fileStoreIds)) {
			return;
		}
		List<Artifact> allArtifacts = fileStoreJpaRepository.findByTenantIdAndFileStoreIdList(tenantId, fileStoreIds);
		if (!CollectionUtils.isEmpty(allArtifacts)) {
			List<Artifact> deletableArtifacts = allArtifacts.stream()
					.filter(this::isDeletableArtifact)
					.collect(Collectors.toList());
			List<Artifact> blockedArtifacts = allArtifacts.stream()
					.filter(a -> !isDeletableArtifact(a))
					.collect(Collectors.toList());
			if (!blockedArtifacts.isEmpty()) {
				for (Artifact blocked : blockedArtifacts) {
					log.warn("SAFETY LOCK: Refusing to delete fileStoreId: {} (module: '{}'). Deletion is disabled or not permitted for this module.",
							blocked.getFileStoreId(), blocked.getModule());
				}
			}
			if (!deletableArtifacts.isEmpty()) {
				cloudFilesManager.deleteFiles(deletableArtifacts);
				fileStoreJpaRepository.deleteAll(deletableArtifacts);
			}
		}
	}

	private boolean isDeletableArtifact(Artifact artifact) {
		if (isBillArtifact(artifact) && Boolean.TRUE.equals(fileStoreConfig.getIsBillAutoDeleteEnabled())) {
			return true;
		}
		return isReportExportArtifact(artifact) && Boolean.TRUE.equals(fileStoreConfig.getIsReportAutoDeleteEnabled());
	}

	private boolean isReportExportArtifact(Artifact artifact) {
		String module = artifact.getModule();
		String configured = fileStoreConfig.getReportAutoDeleteModule();
		return module != null && configured != null && module.trim().equalsIgnoreCase(configured.trim());
	}

	private boolean isBillArtifact(Artifact artifact) {
		String module = artifact.getModule();
		if (module == null) {
			return false;
		}
		String lower = module.toLowerCase();
		return lower.contains("bill") || lower.equalsIgnoreCase("billing-service");
	}
}
