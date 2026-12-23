package gomobile

import (
	"context"
	"errors"
	"io"
	"os"
	"path/filepath"
	"time"

	"github.com/rclone/rclone/fs/object"

	"github.com/rclone/rclone/fs"
	"github.com/rclone/rclone/fs/config"
	"github.com/rclone/rclone/librclone/librclone"

	_ "github.com/rclone/rclone/backend/all"
	_ "github.com/rclone/rclone/lib/plugin"
	_ "golang.org/x/mobile/event/key"
)

func RcloneInitialize(configPath string) string {
	if err := config.SetConfigPath(configPath); err != nil {
		return err.Error()
	}
	librclone.Initialize()
	config.LoadedData()
	return ""
}

func RcloneFinalize() {
	librclone.Finalize()
}

type RcloneRPCResult struct {
	Output string
	Status int
}

func RcloneRPC(method string, input string) *RcloneRPCResult {
	output, status := librclone.RPC(method, input)
	return &RcloneRPCResult{Output: output, Status: status}
}

func RcloneReadACLManifest(remote string) *RcloneRPCResult {
	ctx := context.Background()
	f, err := fs.NewFs(ctx, remote)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	o, err := f.NewObject(ctx, ".rclone-winacl.json")
	if errors.Is(err, fs.ErrorObjectNotFound) {
		return &RcloneRPCResult{Output: "ACL manifest not found", Status: 404}
	}
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	rc, err := o.Open(ctx)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	defer rc.Close()
	data, err := io.ReadAll(io.LimitReader(rc, 64<<20))
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	return &RcloneRPCResult{Output: string(data), Status: 200}
}

func RcloneDownloadFile(remote string, remotePath string, localPath string) *RcloneRPCResult {
	ctx := context.Background()
	f, err := fs.NewFs(ctx, remote)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	o, err := f.NewObject(ctx, remotePath)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	rc, err := o.Open(ctx)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	defer rc.Close()
	if err := os.MkdirAll(filepath.Dir(localPath), 0700); err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	tempPath := localPath + ".part"
	_ = os.Remove(tempPath)
	out, err := os.OpenFile(tempPath, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0600)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	_, copyErr := io.Copy(out, rc)
	closeErr := out.Close()
	if copyErr != nil {
		_ = os.Remove(tempPath)
		return &RcloneRPCResult{Output: copyErr.Error(), Status: 500}
	}
	if closeErr != nil {
		_ = os.Remove(tempPath)
		return &RcloneRPCResult{Output: closeErr.Error(), Status: 500}
	}
	if err := os.Rename(tempPath, localPath); err != nil {
		_ = os.Remove(tempPath)
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	return &RcloneRPCResult{Output: localPath, Status: 200}
}


func RcloneUploadFile(remote string, remotePath string, localPath string, modTimeUnix int64) *RcloneRPCResult {
	ctx := context.Background()
	f, err := fs.NewFs(ctx, remote)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	in, err := os.Open(localPath)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	defer in.Close()
	info, err := in.Stat()
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	modTime := time.UnixMilli(modTimeUnix)
	src := object.NewStaticObjectInfo(remotePath, modTime, info.Size(), true, nil, f)
	_, err = f.Put(ctx, in, src)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	return &RcloneRPCResult{Output: remotePath, Status: 200}
}
